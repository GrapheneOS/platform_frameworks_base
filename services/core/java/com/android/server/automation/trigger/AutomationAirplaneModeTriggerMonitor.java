package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

/** Fires when airplane mode is turned on or off. */
public class AutomationAirplaneModeTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_AIRPLANE_MODE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Airplane mode turns on/off").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        return onOffEvent(intent.getBooleanExtra("state", false));
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return matchOnOff(spec, event);
    }
}
