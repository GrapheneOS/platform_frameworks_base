package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.PowerManager;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationBatterySaverActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BATTERY_SAVER; }

    @Override public String getRequiredPermission() { return "android.permission.DEVICE_POWER"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn battery saver on/off").setCategory("Device")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", context.getSystemService(PowerManager.class).isPowerSaveMode());
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            context.getSystemService(PowerManager.class).setPowerSaveModeEnabled(on);
            return AutomationResult.success();
        } catch (RuntimeException e) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, e.toString());
        }
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prev")) return;
        boolean on = AutomationParams.getBoolean(params, "_prev", false);
        try {
            context.getSystemService(PowerManager.class).setPowerSaveModeEnabled(on);
        } catch (RuntimeException ignored) {
        }
    }
}
