package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationBluetoothActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BLUETOOTH; }

    @Override public String getRequiredPermission() { return "android.permission.BLUETOOTH_PRIVILEGED"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn Bluetooth on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", adapter(context).isEnabled());
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            if (on) adapter(context).enable(); else adapter(context).disable();
            return AutomationResult.success();
        } catch (RuntimeException e) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, e.toString());
        }
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prev")) return;
        boolean on = AutomationParams.getBoolean(params, "_prev", false);
        try {
            if (on) adapter(context).enable(); else adapter(context).disable();
        } catch (RuntimeException ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private static BluetoothAdapter adapter(Context context) {
        // The Bluetooth service rejects system_server calls without an attribution tag.
        BluetoothAdapter a = context.createAttributionContext("automation")
                .getSystemService(BluetoothManager.class).getAdapter();
        if (a == null) throw new IllegalStateException("No Bluetooth adapter");
        return a;
    }
}
