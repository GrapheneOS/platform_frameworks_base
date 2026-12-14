package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

/** Fires once the device has finished booting (and the user is unlocked). */
public class AutomationBootTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_BOOT; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Device finished booting").setCategory("Device")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(Intent.ACTION_BOOT_COMPLETED);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        return new Bundle();
    }
}
