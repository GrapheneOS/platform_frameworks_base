package com.android.server.automation.condition;

import android.app.automation.AutomationTypeDescriptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Maps condition type strings to evaluators. */
public class AutomationConditionRegistry {
    private final Map<String, AutomationConditionEvaluator> mEvaluators = new HashMap<>();

    public synchronized void register(AutomationConditionEvaluator evaluator) {
        mEvaluators.put(evaluator.getType(), evaluator);
    }

    public synchronized boolean has(String type) {
        return mEvaluators.containsKey(type);
    }

    public synchronized AutomationConditionEvaluator get(String type) {
        return mEvaluators.get(type);
    }

    public synchronized List<AutomationTypeDescriptor> getDescriptors() {
        List<AutomationTypeDescriptor> out = new ArrayList<>();
        for (AutomationConditionEvaluator e : mEvaluators.values()) out.add(e.getDescriptor());
        return out;
    }
}
