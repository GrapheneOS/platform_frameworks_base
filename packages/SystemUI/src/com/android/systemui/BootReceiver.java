package com.android.systemui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.ext.power.BatteryChargeLimit;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

import vendor.google.google_battery.IGoogleBattery;

public class BootReceiver extends BroadcastReceiver {
    static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!context.getUser().isSystem()) {
            return;
        }

        if (BatteryChargeLimit.isOptimizationEnabled(context)) {
            setChargingPolicy(policyFor(BatteryChargeLimit.getMode(context)));
        }
    }

    /** The charging policy of a {@link BatteryChargeLimit} mode. */
    public static int policyFor(int mode) {
        switch (mode) {
            case BatteryChargeLimit.MODE_LIMIT:
                return IGoogleBattery.BatteryChargingPolicy.LONGLIFE;
            case BatteryChargeLimit.MODE_UNTIL_ALARM:
                return IGoogleBattery.BatteryChargingPolicy.ADAPTIVE;
            default:
                return IGoogleBattery.BatteryChargingPolicy.DEFAULT;
        }
    }

    /** Sets the Pixel battery charging policy. Returns false if it could not be set. */
    public static boolean setChargingPolicy(int policy) {
        String svc = IGoogleBattery.DESCRIPTOR + "/default";
        IBinder binder = ServiceManager.getService(svc);
        if (binder == null) {
            Log.d(TAG, svc + " is not available");
            return false;
        }
        var service = IGoogleBattery.Stub.asInterface(binder);
        try {
            service.setChargingPolicy(policy);
            Log.d(TAG, "setChargingPolicy to " + policy);
            return true;
        } catch (RemoteException e) {
            Log.e(TAG, "", e);
            return false;
        }
    }
}
