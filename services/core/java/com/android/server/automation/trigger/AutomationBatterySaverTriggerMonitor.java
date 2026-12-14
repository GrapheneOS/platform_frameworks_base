package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.PowerManager;
/** Fires when battery saver is turned on or off. */
public class AutomationBatterySaverTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_BATTERY_SAVER; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Battery saver turns on/off").setCategory("Device")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        return onOffEvent(context.getSystemService(PowerManager.class).isPowerSaveMode());
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return matchOnOff(spec, event);
    }
}
