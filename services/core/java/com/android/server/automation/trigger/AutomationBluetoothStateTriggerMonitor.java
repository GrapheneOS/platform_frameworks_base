package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.bluetooth.BluetoothAdapter;
/** Fires when Bluetooth is turned on or off. */
public class AutomationBluetoothStateTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_BLUETOOTH_STATE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Bluetooth turns on/off").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        int s = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
        if (s == BluetoothAdapter.STATE_ON) return onOffEvent(true);
        if (s == BluetoothAdapter.STATE_OFF) return onOffEvent(false);
        return null;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return matchOnOff(spec, event);
    }
}
