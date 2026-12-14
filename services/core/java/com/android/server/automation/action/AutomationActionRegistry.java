package com.android.server.automation.action;

import android.app.automation.AutomationTypeDescriptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Maps action type strings to executors. */
public class AutomationActionRegistry {
    private final Map<String, AutomationActionExecutor> mExecutors = new HashMap<>();

    public synchronized void register(AutomationActionExecutor executor) {
        mExecutors.put(executor.getType(), executor);
    }

    public synchronized boolean has(String type) {
        return mExecutors.containsKey(type);
    }

    public synchronized AutomationActionExecutor get(String type) {
        return mExecutors.get(type);
    }

    public synchronized List<AutomationTypeDescriptor> getDescriptors() {
        List<AutomationTypeDescriptor> out = new ArrayList<>();
        for (AutomationActionExecutor e : mExecutors.values()) out.add(e.getDescriptor());
        return out;
    }
}
