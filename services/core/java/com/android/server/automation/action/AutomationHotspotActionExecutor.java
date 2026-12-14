package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.net.TetheringManager;
import android.net.wifi.WifiManager;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationHotspotActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_HOTSPOT; }

    @Override public String getRequiredPermission() { return "android.permission.TETHER_PRIVILEGED"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn hotspot on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", context.getSystemService(WifiManager.class).isWifiApEnabled());
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            setHotspot(context, on);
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
            setHotspot(context, on);
        } catch (RuntimeException ignored) {
        }
    }

    private static void setHotspot(Context context, boolean on) {
        TetheringManager tm = context.getSystemService(TetheringManager.class);
        if (on) {
            TetheringManager.TetheringRequest req = new TetheringManager.TetheringRequest.Builder(
                    TetheringManager.TETHERING_WIFI).setShouldShowEntitlementUi(false).build();
            tm.startTethering(req, Runnable::run, new TetheringManager.StartTetheringCallback() {});
        } else {
            tm.stopTethering(TetheringManager.TETHERING_WIFI);
        }
    }
}
