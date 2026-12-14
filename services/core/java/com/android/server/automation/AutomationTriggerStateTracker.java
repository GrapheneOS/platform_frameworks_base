package com.android.server.automation;

import android.app.automation.AutomationRule;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** For TRIGGER_MODE_ALL: remembers when each trigger of a rule last fired. */
public class AutomationTriggerStateTracker {
    private final Map<Integer, long[]> mTimes = new HashMap<>();

    public synchronized void record(int ruleId, int triggerIndex, long now) {
        long[] t = mTimes.get(ruleId);
        if (t == null || triggerIndex >= t.length) {
            long[] bigger = new long[Math.max(triggerIndex + 1, t == null ? 0 : t.length)];
            if (t != null) System.arraycopy(t, 0, bigger, 0, t.length);
            t = bigger;
            mTimes.put(ruleId, t);
        }
        t[triggerIndex] = now;
    }

    /** True when every trigger of the rule fired within the rule's window. */
    public synchronized boolean isSatisfied(AutomationRule rule, long now) {
        long[] t = mTimes.get(rule.id);
        if (t == null || t.length < rule.triggers.size()) return false;
        for (int i = 0; i < rule.triggers.size(); i++) {
            if (t[i] == 0 || now - t[i] > rule.triggerWindowMillis) return false;
        }
        return true;
    }

    public synchronized void reset(int ruleId) {
        long[] t = mTimes.get(ruleId);
        if (t != null) Arrays.fill(t, 0);
    }

    public synchronized void clearAll() {
        mTimes.clear();
    }
}
