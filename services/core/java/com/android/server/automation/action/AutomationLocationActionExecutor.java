package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.app.ActivityManager;
import android.location.LocationManager;
import android.os.UserHandle;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationLocationActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_LOCATION; }

    @Override public String getRequiredPermission() { return "android.permission.WRITE_SECURE_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn location on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", context.getSystemService(LocationManager.class).isLocationEnabledForUser(UserHandle.of(ActivityManager.getCurrentUser())));
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            context.getSystemService(LocationManager.class).setLocationEnabledForUser(on, UserHandle.of(ActivityManager.getCurrentUser()));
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
            context.getSystemService(LocationManager.class).setLocationEnabledForUser(on, UserHandle.of(ActivityManager.getCurrentUser()));
        } catch (RuntimeException ignored) {
        }
    }
}
