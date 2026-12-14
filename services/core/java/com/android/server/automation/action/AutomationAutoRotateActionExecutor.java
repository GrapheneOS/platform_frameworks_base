package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationAutoRotateActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_AUTO_ROTATE; }

    @Override public String getRequiredPermission() { return "android.permission.WRITE_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn auto-rotate on/off").setCategory("Display")
                .addBoolean("enabled", "Auto-rotate on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", Settings.System.getIntForUser(context.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0, UserHandle.USER_CURRENT) == 1);
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            Settings.System.putIntForUser(context.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0, UserHandle.USER_CURRENT);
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
            Settings.System.putIntForUser(context.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0, UserHandle.USER_CURRENT);
        } catch (RuntimeException ignored) {
        }
    }
}
