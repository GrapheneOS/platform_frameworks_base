package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;

/** Param "mode": 0 turn screen off (lock), 1 turn screen on. */
public class AutomationScreenActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_SCREEN; }

    @Override public String getRequiredPermission() { return "android.permission.DEVICE_POWER"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn screen on/off").setCategory("Device")
                .addEnum("mode", "Action", "Turn screen off", "Turn screen on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        PowerManager pm = context.getSystemService(PowerManager.class);
        if (AutomationParams.getInt(params, "mode", 0) == 0) {
            pm.goToSleep(SystemClock.uptimeMillis(), PowerManager.GO_TO_SLEEP_REASON_APPLICATION, 0);
        } else {
            pm.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION, "automation");
        }
        return AutomationResult.success();
    }
}
