package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;

/**
 * Fires when a Bluetooth device connects or disconnects.
 * Params: "state" 0 any / 1 connected / 2 disconnected; "address" optional device: its name or
 * its address (AA:BB:...), picked from the paired devices or typed.
 */
public class AutomationBluetoothTriggerMonitor extends AutomationTriggerMonitor {
    private Context mContext;
    private BroadcastReceiver mReceiver;

    @Override public String getType() { return AutomationTypes.TRIGGER_BLUETOOTH; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Bluetooth device connects/disconnects").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Connected", "Disconnected")
                .addBluetoothDevice("address", "Device (optional)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                Bundle e = new Bundle();
                e.putBoolean("connected", BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction()));
                e.putString("address", d == null ? "" : d.getAddress());
                String name = null;
                try {
                    if (d != null) name = d.getName();
                } catch (RuntimeException ex) {
                    // No name available: only the address can match.
                }
                e.putString("name", name == null ? "" : name);
                listener.onTriggered(getType(), e);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        context.registerReceiverForAllUsers(mReceiver, f, null, handler);
    }

    @Override
    public void stop() {
        if (mReceiver != null) {
            mContext.unregisterReceiver(mReceiver);
            mReceiver = null;
        }
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int state = AutomationParams.getInt(spec.params, "state", 0);
        boolean connected = event.getBoolean("connected");
        if (state == 1 && !connected) return false;
        if (state == 2 && connected) return false;
        String want = AutomationParams.getString(spec.params, "address", "");
        want = want.trim();
        return want.isEmpty() || want.equalsIgnoreCase(event.getString("address", ""))
                || want.equalsIgnoreCase(event.getString("name", ""));
    }
}
