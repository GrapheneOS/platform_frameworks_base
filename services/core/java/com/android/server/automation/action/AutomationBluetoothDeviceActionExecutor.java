package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import java.util.Set;

/** Params "mode" (0 connect, 1 disconnect) and "name" (paired device name; empty = all paired devices). */
public class AutomationBluetoothDeviceActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BLUETOOTH_DEVICE; }

    @Override public String getRequiredPermission() { return "android.permission.BLUETOOTH_PRIVILEGED"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Connect/disconnect Bluetooth device").setCategory("Connectivity")
                .addEnum("mode", "Action", "Connect", "Disconnect")
                .addBluetoothDevice("name", "Paired device (empty = all)")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        // The Bluetooth service rejects system_server calls without an attribution tag.
        BluetoothAdapter a = context.createAttributionContext("automation")
                .getSystemService(BluetoothManager.class).getAdapter();
        if (a == null || !a.isEnabled()) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, "Bluetooth is off");
        }
        String name = AutomationParams.getString(params, "name", "").trim();
        boolean connect = AutomationParams.getInt(params, "mode", 0) == 0;
        Set<BluetoothDevice> bonded = a.getBondedDevices();
        int count = 0;
        for (BluetoothDevice d : bonded) {
            if (!name.isEmpty() && !name.equalsIgnoreCase(d.getName())
                    && !name.equalsIgnoreCase(d.getAddress())) {
                continue;
            }
            if (connect) d.connect(); else d.disconnect();
            count++;
        }
        return count > 0 ? AutomationResult.success()
                : AutomationResult.failure(AutomationErrorCodes.INTERNAL, "No paired device named " + name);
    }
}
