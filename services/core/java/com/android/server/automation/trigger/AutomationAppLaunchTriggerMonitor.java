package com.android.server.automation.trigger;

import android.app.ActivityTaskManager;
import android.app.ActivityTaskManager.RootTaskInfo;
import android.app.TaskStackListener;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.RemoteException;
import android.text.TextUtils;
import android.util.Slog;

/**
 * Fires when an app comes to the foreground or leaves it.
 * Params: "event" 0 app opened, 1 app closed (left the foreground); "package" app package name.
 */
public class AutomationAppLaunchTriggerMonitor extends AutomationTriggerMonitor {
    private static final String TAG = "AutomationAppLaunch";

    private Handler mHandler;
    private TaskStackListener mListener;
    private String mForeground;

    @Override public String getType() { return AutomationTypes.TRIGGER_APP_LAUNCH; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("App opened/closed").setCategory("Apps")
                .addEnum("event", "When", "App opened", "App closed")
                .addString("package", "App")
                .build();
    }

    private static String currentForeground() {
        try {
            RootTaskInfo info = ActivityTaskManager.getService().getFocusedRootTaskInfo();
            return (info != null && info.topActivity != null) ? info.topActivity.getPackageName() : null;
        } catch (RemoteException | RuntimeException e) {
            return null;
        }
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mHandler = handler;
        mForeground = currentForeground();
        // Callbacks may come with window manager state in flux; re-read on our own thread.
        mListener = new TaskStackListener() {
            @Override public void onTaskStackChanged() {
                mHandler.post(() -> check(listener));
            }
        };
        try {
            ActivityTaskManager.getService().registerTaskStackListener(mListener);
        } catch (RemoteException e) {
            Slog.w(TAG, "Cannot register task stack listener", e);
        }
    }

    private void check(Listener listener) {
        String now = currentForeground();
        if (now == null || TextUtils.equals(now, mForeground)) return;
        Bundle e = new Bundle();
        e.putString("opened", now);
        e.putString("closed", mForeground);
        mForeground = now;
        listener.onTriggered(getType(), e);
    }

    @Override
    public void stop() {
        if (mListener == null) return;
        try {
            ActivityTaskManager.getService().unregisterTaskStackListener(mListener);
        } catch (RemoteException e) {
            Slog.w(TAG, "Cannot unregister task stack listener", e);
        }
        mListener = null;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        String pkg = AutomationParams.getString(spec.params, "package", "").trim();
        if (pkg.isEmpty()) return false;
        int kind = AutomationParams.getInt(spec.params, "event", 0);
        return pkg.equals(event.getString(kind == 0 ? "opened" : "closed"));
    }
}
