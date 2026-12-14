package com.android.server.automation;

import java.util.HashSet;
import java.util.Set;

/**
 * Stops runaway chains (rule A triggers rule B triggers rule A...):
 * a rule cannot start again while it is still running, and only
 * MAX_CONCURRENT rules may run at the same time.
 */
public class AutomationLoopGuard {
    static final int MAX_CONCURRENT = 8;

    private final Set<Integer> mRunning = new HashSet<>();

    public synchronized boolean tryEnter(int ruleId) {
        if (mRunning.contains(ruleId) || mRunning.size() >= MAX_CONCURRENT) return false;
        mRunning.add(ruleId);
        return true;
    }

    public synchronized void exit(int ruleId) {
        mRunning.remove(ruleId);
    }
}
