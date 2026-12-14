package com.android.server.automation;

import android.app.automation.AutomationRule;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Enforces per-rule cooldown and a maximum number of runs per minute. */
public class AutomationCooldownTracker {
    static final int MAX_RUNS_PER_MINUTE = 10;
    private static final long MINUTE_MS = 60_000L;

    private final Map<Integer, Long> mLastRun = new HashMap<>();
    private final Map<Integer, ArrayDeque<Long>> mRuns = new HashMap<>();

    public synchronized boolean canRun(AutomationRule rule, long now) {
        Long last = mLastRun.get(rule.id);
        if (last != null && rule.cooldownMillis > 0 && now - last < rule.cooldownMillis) return false;
        ArrayDeque<Long> q = mRuns.get(rule.id);
        if (q != null) {
            while (!q.isEmpty() && now - q.peekFirst() > MINUTE_MS) q.pollFirst();
            if (q.size() >= MAX_RUNS_PER_MINUTE) return false;
        }
        return true;
    }

    public synchronized void markRun(int ruleId, long now) {
        mLastRun.put(ruleId, now);
        ArrayDeque<Long> q = mRuns.get(ruleId);
        if (q == null) {
            q = new ArrayDeque<>();
            mRuns.put(ruleId, q);
        }
        q.addLast(now);
    }

    public synchronized void retainOnly(Set<Integer> ruleIds) {
        mLastRun.keySet().retainAll(ruleIds);
        mRuns.keySet().retainAll(ruleIds);
    }
}
