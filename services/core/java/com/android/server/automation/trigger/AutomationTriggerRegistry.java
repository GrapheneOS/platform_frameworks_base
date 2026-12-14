package com.android.server.automation.trigger;

import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.content.Context;
import android.os.Handler;
import android.util.Slog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Maps type strings to monitors and starts/stops them lazily. */
public class AutomationTriggerRegistry {
    private static final String TAG = "AutomationTriggerRegistry";

    private final Map<String, AutomationTriggerMonitor> mMonitors = new HashMap<>();
    private final Set<String> mRunning = new HashSet<>();

    public synchronized void register(AutomationTriggerMonitor monitor) {
        mMonitors.put(monitor.getType(), monitor);
    }

    public synchronized boolean has(String type) {
        return mMonitors.containsKey(type);
    }

    public synchronized AutomationTriggerMonitor get(String type) {
        return mMonitors.get(type);
    }

    public synchronized List<AutomationTypeDescriptor> getDescriptors() {
        List<AutomationTypeDescriptor> out = new ArrayList<>();
        for (AutomationTriggerMonitor m : mMonitors.values()) out.add(m.getDescriptor());
        return out;
    }

    /** Start monitors that are needed, stop the ones that are not, refresh specs. */
    public synchronized void sync(Context context, Handler handler,
            Map<String, List<AutomationTriggerSpec>> needed,
            AutomationTriggerMonitor.Listener listener) {
        for (String type : new ArrayList<>(mRunning)) {
            if (!needed.containsKey(type)) {
                stopQuietly(mMonitors.get(type));
                mRunning.remove(type);
            }
        }
        for (Map.Entry<String, List<AutomationTriggerSpec>> e : needed.entrySet()) {
            AutomationTriggerMonitor m = mMonitors.get(e.getKey());
            if (m == null) continue;
            try {
                if (!mRunning.contains(e.getKey())) {
                    m.start(context, handler, listener);
                    mRunning.add(e.getKey());
                }
                m.onSpecsChanged(e.getValue());
            } catch (RuntimeException ex) {
                Slog.e(TAG, "Failed to start trigger " + e.getKey(), ex);
            }
        }
    }

    public synchronized void stopAll() {
        for (String type : new ArrayList<>(mRunning)) stopQuietly(mMonitors.get(type));
        mRunning.clear();
    }

    private void stopQuietly(AutomationTriggerMonitor m) {
        if (m == null) return;
        try {
            m.stop();
        } catch (RuntimeException ex) {
            Slog.e(TAG, "Failed to stop trigger " + m.getType(), ex);
        }
    }
}
