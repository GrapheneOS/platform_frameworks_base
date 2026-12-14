package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;
import android.os.Bundle;

/**
 * Fires when the connected Wi-Fi network's signal crosses a level.
 * Params: "event" 0 drops below the level, 1 rises above it;
 *         "level" 0 very weak (-85 dBm), 1 weak (-75), 2 fair (-65), 3 good (-55).
 */
public class AutomationWifiSignalTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    private static final int[] LEVELS_DBM = {-85, -75, -65, -55};
    private static final int INVALID = -127;

    private int mLast = INVALID;

    @Override public String getType() { return AutomationTypes.TRIGGER_WIFI_SIGNAL; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Wi-Fi signal strength").setCategory("Connectivity")
                .addEnum("event", "When", "Drops below", "Rises above")
                .addEnum("level", "Signal level", "Very weak (-85 dBm)", "Weak (-75 dBm)",
                        "Fair (-65 dBm)", "Good (-55 dBm)")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(WifiManager.RSSI_CHANGED_ACTION);
    }

    @Override protected void onStarted(Context context) {
        mLast = INVALID;
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        int rssi = intent.getIntExtra(WifiManager.EXTRA_NEW_RSSI, INVALID);
        if (rssi == INVALID || rssi >= 0) return null;
        int prev = mLast;
        mLast = rssi;
        if (prev == INVALID) return null;   // the first reading is only a starting point
        Bundle e = new Bundle();
        e.putInt("rssi", rssi);
        e.putInt("prevRssi", prev);
        return e;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int idx = Math.max(0, Math.min(LEVELS_DBM.length - 1,
                AutomationParams.getInt(spec.params, "level", 1)));
        int threshold = LEVELS_DBM[idx];
        int now = event.getInt("rssi");
        int prev = event.getInt("prevRssi");
        if (AutomationParams.getInt(spec.params, "event", 0) == 0) {
            return prev >= threshold && now < threshold;
        }
        return prev < threshold && now >= threshold;
    }
}
