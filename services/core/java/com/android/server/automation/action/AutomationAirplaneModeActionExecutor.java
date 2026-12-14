package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.net.ConnectivityManager;
import android.provider.Settings;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationAirplaneModeActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_AIRPLANE_MODE; }

    @Override public String getRequiredPermission() { return "android.permission.NETWORK_AIRPLANE_MODE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn airplane mode on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", Settings.Global.getInt(context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1);
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            context.getSystemService(ConnectivityManager.class).setAirplaneMode(on);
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
            context.getSystemService(ConnectivityManager.class).setAirplaneMode(on);
        } catch (RuntimeException ignored) {
        }
    }
}
