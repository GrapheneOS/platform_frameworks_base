package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.net.wifi.WifiManager;
/** Fires when the Wi-Fi hotspot is turned on or off. */
public class AutomationHotspotTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_HOTSPOT; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Hotspot turns on/off").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(WifiManager.WIFI_AP_STATE_CHANGED_ACTION);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        int s = intent.getIntExtra(WifiManager.EXTRA_WIFI_AP_STATE, WifiManager.WIFI_AP_STATE_FAILED);
        if (s == WifiManager.WIFI_AP_STATE_ENABLED) return onOffEvent(true);
        if (s == WifiManager.WIFI_AP_STATE_DISABLED) return onOffEvent(false);
        return null;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return matchOnOff(spec, event);
    }
}
