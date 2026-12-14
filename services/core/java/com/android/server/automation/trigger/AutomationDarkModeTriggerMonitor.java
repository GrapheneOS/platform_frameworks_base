package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

/** Fires when dark theme is turned on or off (only on a real change). */
public class AutomationDarkModeTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_DARK_MODE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Dark mode turns on/off").setCategory("Display")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        boolean night = context.getResources().getConfiguration().isNightModeActive();
        if (mLast != null && mLast == night) return null;
        mLast = night;
        return onOffEvent(night);
    }

    private Boolean mLast;

    @Override protected void onStarted(Context context) {
        mLast = context.getResources().getConfiguration().isNightModeActive();
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return matchOnOff(spec, event);
    }
}
