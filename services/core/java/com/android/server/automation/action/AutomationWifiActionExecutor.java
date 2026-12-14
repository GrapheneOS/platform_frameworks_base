package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Bundle;

/** Param "enabled" (boolean). */
public class AutomationWifiActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_WIFI; }

    @Override public String getRequiredPermission() { return "android.permission.CHANGE_WIFI_STATE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn Wi-Fi on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    @SuppressWarnings("deprecation")
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        WifiManager wm = context.getSystemService(WifiManager.class);
        params.putBoolean("_prev", wm.isWifiEnabled());
        boolean ok = wm.setWifiEnabled(AutomationParams.getBoolean(params, "enabled", true));
        return ok ? AutomationResult.success()
                : AutomationResult.failure(AutomationErrorCodes.INTERNAL, "setWifiEnabled failed");
    }

    @Override
    @SuppressWarnings("deprecation")
    public void rollback(Context context, Bundle params) {
        if (AutomationParams.has(params, "_prev")) {
            context.getSystemService(WifiManager.class)
                    .setWifiEnabled(AutomationParams.getBoolean(params, "_prev", true));
        }
    }
}
