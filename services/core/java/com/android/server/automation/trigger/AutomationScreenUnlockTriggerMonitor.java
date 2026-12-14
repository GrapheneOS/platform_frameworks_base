package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

/** Fires when the user unlocks the device (passes the lock screen). */
public class AutomationScreenUnlockTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_SCREEN_UNLOCK; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Device unlocked").setCategory("Device")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(Intent.ACTION_USER_PRESENT);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        return new Bundle();
    }
}
