package com.android.server.automation.condition;

import android.app.ActivityTaskManager;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.RemoteException;

/**
 * True when the given package is the app currently on screen.
 * Param "package". Use a NOT group to express "when this app is NOT in front".
 * Hidden API: on Android 11 and older use getFocusedStackInfo() and the field
 * "topActivity" of ActivityManager.StackInfo.
 */
public class AutomationForegroundAppConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_FOREGROUND_APP; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("App is in the foreground").setCategory("Apps")
                .addString("package", "Package name")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        String want = AutomationParams.getString(params, "package", null);
        if (want == null) return false;
        try {
            ActivityTaskManager.RootTaskInfo info =
                    ActivityTaskManager.getService().getFocusedRootTaskInfo();
            return info != null && info.topActivity != null
                    && want.equals(info.topActivity.getPackageName());
        } catch (RemoteException e) {
            return false;
        }
    }
}
