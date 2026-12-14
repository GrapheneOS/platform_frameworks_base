package com.android.server.automation.action;

import android.app.automation.AutomationActionSpec;
import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.util.Slog;

import com.android.server.automation.AutomationAuditLog;
import com.android.server.automation.AutomationPermissionChecker;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Runs the actions of a rule: sequential or parallel, per-action delay and timeout,
 * permission re-check at execution time, failure policy (continue / stop / rollback).
 */
public class AutomationActionRunner {
    private static final String TAG = "AutomationActionRunner";
    private static final long ACTION_TIMEOUT_MS = 10_000L;

    private final Context mContext;
    private final AutomationActionRegistry mRegistry;
    private final AutomationAuditLog mAudit;
    private final AutomationPermissionChecker mPermissions;
    private final ScheduledExecutorService mScheduler = Executors.newScheduledThreadPool(2);
    private final ExecutorService mWorkers = Executors.newCachedThreadPool();

    /** State of one rule execution. */
    private static final class RunState {
        final AutomationRule rule;
        final Bundle event;
        final Bundle[] params;
        final boolean[] succeeded;
        final AtomicBoolean anyFailure = new AtomicBoolean();
        final AtomicInteger pending;
        final Consumer<AutomationResult> done;

        RunState(AutomationRule rule, Bundle event, Consumer<AutomationResult> done) {
            this.rule = rule;
            this.event = event;
            this.done = done;
            int n = rule.actions.size();
            params = new Bundle[n];
            succeeded = new boolean[n];
            pending = new AtomicInteger(n);
            for (int i = 0; i < n; i++) {
                Bundle p = new Bundle(rule.actions.get(i).params);
                p.putInt(AutomationTypes.EXTRA_OWNER_UID, rule.ownerUid);
                p.putString(AutomationTypes.EXTRA_OWNER_PACKAGE, rule.ownerPackage);
                p.putInt(AutomationTypes.EXTRA_RULE_ID, rule.id);
                params[i] = p;
            }
        }
    }

    public AutomationActionRunner(Context context, AutomationActionRegistry registry,
            AutomationAuditLog audit, AutomationPermissionChecker permissions) {
        mContext = context;
        mRegistry = registry;
        mAudit = audit;
        mPermissions = permissions;
    }

    /** Starts the rule's actions and returns immediately; {@code done} is called once at the end. */
    public void run(AutomationRule rule, Bundle event, Consumer<AutomationResult> done) {
        RunState s = new RunState(rule, event, done);
        if (rule.actions.isEmpty()) {
            finish(s);
            return;
        }
        if (rule.actionMode == AutomationRule.ACTION_MODE_PARALLEL) {
            for (int i = 0; i < rule.actions.size(); i++) {
                final int index = i;
                mScheduler.schedule(() -> {
                    executeOne(s, index);
                    if (s.pending.decrementAndGet() == 0) {
                        if (s.anyFailure.get()
                                && rule.onActionFailure == AutomationRule.ON_FAILURE_ROLLBACK) {
                            rollback(s);
                        }
                        finish(s);
                    }
                }, delayOf(rule.actions.get(i)), TimeUnit.MILLISECONDS);
            }
        } else {
            step(s, 0);
        }
    }

    private static long delayOf(AutomationActionSpec spec) {
        return Math.max(0L, spec.delayMillis);
    }

    private void step(RunState s, int index) {
        if (index >= s.rule.actions.size()) {
            finish(s);
            return;
        }
        mScheduler.schedule(() -> {
            boolean ok = executeOne(s, index);
            if (!ok && s.rule.onActionFailure != AutomationRule.ON_FAILURE_CONTINUE) {
                if (s.rule.onActionFailure == AutomationRule.ON_FAILURE_ROLLBACK) rollback(s);
                finish(s);
                return;
            }
            step(s, index + 1);
        }, delayOf(s.rule.actions.get(index)), TimeUnit.MILLISECONDS);
    }

    private boolean executeOne(RunState s, int index) {
        AutomationActionSpec spec = s.rule.actions.get(index);
        AutomationResult result;
        AutomationActionExecutor ex = mRegistry.get(spec.type);
        if (ex == null) {
            result = AutomationResult.failure(AutomationErrorCodes.UNKNOWN_TYPE, "unknown action");
        } else if (!mPermissions.ownerHolds(s.rule.ownerUid, s.rule.ownerPackage,
                ex.getRequiredPermission())) {
            result = AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED,
                    "owner lacks " + ex.getRequiredPermission());
        } else {
            Future<AutomationResult> f =
                    mWorkers.submit(() -> ex.execute(mContext, s.params[index], s.event));
            try {
                result = f.get(ACTION_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                f.cancel(true);
                result = AutomationResult.failure(AutomationErrorCodes.TIMEOUT, "timed out");
            } catch (Exception e) {
                Slog.e(TAG, "Action " + spec.type + " failed", e);
                result = AutomationResult.failure(AutomationErrorCodes.INTERNAL, String.valueOf(e));
            }
        }
        if (result == null) result = AutomationResult.failure(AutomationErrorCodes.INTERNAL, "null result");
        s.succeeded[index] = result.success;
        if (!result.success) s.anyFailure.set(true);
        mAudit.add(s.rule.id, result.success ? "ACTION_OK" : "ACTION_FAILED",
                spec.type + (result.message == null ? "" : ": " + result.message));
        return result.success;
    }

    private void rollback(RunState s) {
        for (int i = s.rule.actions.size() - 1; i >= 0; i--) {
            if (!s.succeeded[i]) continue;
            AutomationActionExecutor ex = mRegistry.get(s.rule.actions.get(i).type);
            if (ex == null) continue;
            try {
                ex.rollback(mContext, s.params[i]);
                mAudit.add(s.rule.id, "ROLLBACK", s.rule.actions.get(i).type);
            } catch (RuntimeException e) {
                Slog.e(TAG, "Rollback failed for " + s.rule.actions.get(i).type, e);
            }
        }
    }

    private void finish(RunState s) {
        int failed = 0;
        for (int i = 0; i < s.succeeded.length; i++) if (!s.succeeded[i]) failed++;
        AutomationResult r = failed == 0
                ? AutomationResult.success(s.rule.id)
                : AutomationResult.failure(AutomationErrorCodes.INTERNAL,
                        failed + " of " + s.succeeded.length + " actions did not succeed");
        s.done.accept(r);
    }
}
