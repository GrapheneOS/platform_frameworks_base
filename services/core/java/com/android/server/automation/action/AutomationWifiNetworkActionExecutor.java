package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

/** Params "mode" (0 connect, 1 disconnect), "ssid", "password" (empty for open networks). */
public class AutomationWifiNetworkActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_WIFI_NETWORK; }

    @Override public String getRequiredPermission() { return "android.permission.NETWORK_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Connect/disconnect Wi-Fi network").setCategory("Connectivity")
                .addEnum("mode", "Action", "Connect", "Disconnect")
                .addWifiNetwork("ssid", "Network name")
                .addString("password", "Password (connect only)")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        WifiManager wm = context.getSystemService(WifiManager.class);
        String ssid = AutomationParams.getString(params, "ssid", "").trim();
        if (AutomationParams.getInt(params, "mode", 0) == 1) {
            WifiInfo info = wm.getConnectionInfo();
            String current = info == null ? "" : info.getSSID().replace("\"", "");
            if (ssid.isEmpty() || ssid.equals(current)) wm.disconnect();
            return AutomationResult.success();
        }
        if (ssid.isEmpty()) {
            return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, "Network name is empty");
        }
        if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
        String password = AutomationParams.getString(params, "password", "");
        WifiConfiguration config = new WifiConfiguration();
        config.SSID = "\"" + ssid + "\"";
        if (password.isEmpty()) {
            config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN);
        } else {
            config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK);
            config.preSharedKey = "\"" + password + "\"";
        }
        int netId = wm.addNetwork(config);
        if (netId < 0) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, "Could not add network " + ssid);
        }
        wm.enableNetwork(netId, true);
        wm.reconnect();
        return AutomationResult.success();
    }
}
