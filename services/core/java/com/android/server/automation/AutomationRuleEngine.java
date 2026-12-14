package com.android.server.automation;

import android.app.automation.AutomationConditionGroup;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTriggerSpec;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Slog;

import com.android.server.automation.action.AutomationActionRunner;
import com.android.server.automation.condition.AutomationConditionGroupEvaluator;
import com.android.server.automation.trigger.AutomationTriggerMonitor;
import com.android.server.automation.trigger.AutomationTriggerRegistry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Core pipeline: trigger fired -> match rules -> cooldown/loop guard ->
 * restrict conditions -> allow conditions -> run actions.
 * All work happens on the service handler thread.
 */
public class AutomationRuleEngine implements AutomationTriggerMonitor.Listener {
    private static final String TAG = "AutomationRuleEngine";

    public interface Callback {
        void onRuleExecuted(AutomationRule rule, AutomationResult result);
        void onRuleBlocked(AutomationRule rule, String reason);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final AutomationTriggerRegistry mTriggers;
    private final AutomationConditionGroupEvaluator mEvaluator;
    private final AutomationActionRunner mRunner;
    private final AutomationAuditLog mAudit;
    private final Callback mCallback;

    private final AutomationRuleIndex mIndex = new AutomationRuleIndex();
    private final AutomationTriggerStateTracker mStateTracker = new AutomationTriggerStateTracker();
    private final AutomationCooldownTracker mCooldown = new AutomationCooldownTracker();
    private final AutomationLoopGuard mLoopGuard = new AutomationLoopGuard();

    private List<AutomationRule> mLastRules = new ArrayList<>();   // handler thread only
    private boolean mPaused;                                        // handler thread only
    /** One-time rules that already ran; cleared when the rule is disabled so it can be re-armed. */
    private final Set<Integer> mOnceFired = new HashSet<>();           // handler thread only

    public AutomationRuleEngine(Context context, Handler handler,
            AutomationTriggerRegistry triggers, AutomationConditionGroupEvaluator evaluator,
            AutomationActionRunner runner, AutomationAuditLog audit, Callback callback) {
        mContext = context;
        mHandler = handler;
        mTriggers = triggers;
        mEvaluator = evaluator;
        mRunner = runner;
        mAudit = audit;
        mCallback = callback;
    }

    /** Replaces the active rule set. Can be called from any thread. */
    public void setRules(Collection<AutomationRule> rules) {
        List<AutomationRule> copy = new ArrayList<>(rules);
        mHandler.post(() -> {
            mLastRules = copy;
            Set<Integer> ids = new HashSet<>();
            for (AutomationRule r : copy) ids.add(r.id);
            mCooldown.retainOnly(ids);
            for (AutomationRule r : copy) if (!r.enabled) mOnceFired.remove(r.id);
            mOnceFired.retainAll(ids);
            mStateTracker.clearAll();
            applyRules();
        });
    }

    /** Pause or resume all automation; monitors are stopped while paused to save battery. */
    public void setPaused(boolean paused) {
        mHandler.post(() -> {
            mPaused = paused;
            applyRules();
        });
    }

    private void applyRules() {
        if (mPaused) {
            mIndex.rebuild(new ArrayList<AutomationRule>());
        } else {
            mIndex.rebuild(mLastRules);
        }
        mTriggers.sync(mContext, mHandler, mIndex.getNeededSpecs(), this);
    }

    @Override
    public void onTriggered(String type, Bundle event) {
        mHandler.post(() -> handle(type, event));
    }

    private void handle(String type, Bundle event) {
        if (mPaused) return;
        AutomationTriggerMonitor monitor = mTriggers.get(type);
        if (monitor == null) return;
        long now = SystemClock.elapsedRealtime();
        long wallNow = System.currentTimeMillis();

        for (AutomationRule rule : mIndex.getRules(type)) {
            // Outside its dates, or a one-time rule that already ran: not active, stay quiet.
            if (!rule.isWithinSchedule(wallNow)) continue;
            if (rule.scheduleMode == AutomationRule.SCHEDULE_ONCE && mOnceFired.contains(rule.id)) {
                continue;
            }
            List<Integer> matched = new ArrayList<>();
            for (int i = 0; i < rule.triggers.size(); i++) {
                AutomationTriggerSpec spec = rule.triggers.get(i);
                if (type.equals(spec.type) && monitor.matches(spec, event)) matched.add(i);
            }
            if (matched.isEmpty()) continue;

            if (rule.triggerMode == AutomationRule.TRIGGER_MODE_ALL) {
                for (int i : matched) mStateTracker.record(rule.id, i, now);
                if (!mStateTracker.isSatisfied(rule, now)) continue;
                mStateTracker.reset(rule.id);
            }
            evaluateAndRun(rule, event, now);
        }
    }

    private void evaluateAndRun(AutomationRule rule, Bundle event, long now) {
        if (!mCooldown.canRun(rule, now)) {
            block(rule, "cooldown or rate limit");
            return;
        }
        if (!mLoopGuard.tryEnter(rule.id)) {
            block(rule, "loop guard (rule already running or too many running)");
            return;
        }
        try {
            AutomationConditionGroup restrict = rule.restrictConditions;
            if (restrict != null && !restrict.isEmpty() && mEvaluator.evaluate(restrict)) {
                mLoopGuard.exit(rule.id);
                block(rule, "restricted by a restrict condition");
                return;
            }
            AutomationConditionGroup allow = rule.allowConditions;
            if (allow != null && !allow.isEmpty() && !mEvaluator.evaluate(allow)) {
                mLoopGuard.exit(rule.id);
                block(rule, "allow conditions not satisfied");
                return;
            }
        } catch (RuntimeException e) {
            mLoopGuard.exit(rule.id);
            Slog.e(TAG, "Condition evaluation failed for rule " + rule.id, e);
            block(rule, "condition error: " + e);
            return;
        }

        mCooldown.markRun(rule.id, now);
        if (rule.scheduleMode == AutomationRule.SCHEDULE_ONCE) mOnceFired.add(rule.id);
        mAudit.add(rule.id, "RUNNING", rule.name);
        mRunner.run(rule, event, result -> {
            mLoopGuard.exit(rule.id);
            mAudit.add(rule.id, result.success ? "DONE" : "DONE_WITH_ERRORS", result.message);
            mCallback.onRuleExecuted(rule, result);
        });
    }

    private void block(AutomationRule rule, String reason) {
        mAudit.add(rule.id, "BLOCKED", reason);
        mCallback.onRuleBlocked(rule, reason);
    }
}
