package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;

/** Param "ssid": exact network name. Empty ssid means "connected to any Wi-Fi". */
public class AutomationWifiConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_WIFI; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Connected to Wi-Fi").setCategory("Connectivity")
                .addWifiNetwork("ssid", "Network name (empty = any)")
                .build();
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean evaluate(Context context, Bundle params) {
        WifiManager wm = context.getSystemService(WifiManager.class);
        WifiInfo info = wm.getConnectionInfo();
        if (info == null || info.getNetworkId() == -1) return false;
        String want = AutomationParams.getString(params, "ssid", "");
        if (want.isEmpty()) return true;
        String ssid = info.getSSID();
        if (ssid != null && ssid.length() > 1 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
            ssid = ssid.substring(1, ssid.length() - 1);
        }
        return want.equals(ssid);
    }
}
