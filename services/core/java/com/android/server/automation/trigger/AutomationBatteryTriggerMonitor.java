package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;

/**
 * Fires on battery level change or charging state change.
 * Params: "event" 0 level drops to value / 1 starts charging / 2 stops charging /
 *         3 charged to value;
 *         "levelBelow" (percent, used when event = 0; fires once when the level drops to it);
 *         "levelAbove" (percent, used when event = 3; fires once when the level rises to it).
 */
public class AutomationBatteryTriggerMonitor extends AutomationTriggerMonitor {
    private Context mContext;
    private BroadcastReceiver mReceiver;
    private int mLastLevel = -1;
    private boolean mLastPlugged;

    @Override public String getType() { return AutomationTypes.TRIGGER_BATTERY; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Battery").setCategory("Device")
                .addEnum("event", "When", "Level drops to value", "Starts charging",
                        "Stops charging", "Charged to value")
                .addInt("levelBelow", "Level percent (for 'drops to')")
                .addInt("levelAbove", "Level percent (for 'charged to')")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mLastLevel = -1;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                handleBattery(intent, listener);
            }
        };
        Intent sticky = context.registerReceiverForAllUsers(mReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, handler);
        if (sticky != null) {
            mLastLevel = levelOf(sticky);
            mLastPlugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
    }

    private static int levelOf(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return (level < 0 || scale <= 0) ? -1 : level * 100 / scale;
    }

    private void handleBattery(Intent intent, Listener listener) {
        int level = levelOf(intent);
        boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        if (level < 0) return;
        if (mLastLevel == -1) {
            mLastLevel = level;
            mLastPlugged = plugged;
            return;
        }
        if (level == mLastLevel && plugged == mLastPlugged) return;
        Bundle e = new Bundle();
        e.putInt("level", level);
        e.putInt("prevLevel", mLastLevel);
        e.putBoolean("charging", plugged);
        e.putBoolean("chargingChanged", plugged != mLastPlugged);
        mLastLevel = level;
        mLastPlugged = plugged;
        listener.onTriggered(getType(), e);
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
        int kind = AutomationParams.getInt(spec.params, "event", 0);
        if (kind == 1) return event.getBoolean("chargingChanged") && event.getBoolean("charging");
        if (kind == 2) return event.getBoolean("chargingChanged") && !event.getBoolean("charging");
        if (kind == 3) {
            int above = AutomationParams.getInt(spec.params, "levelAbove", 0);
            if (above <= 0) return true;
            return event.getInt("prevLevel") < above && event.getInt("level") >= above;
        }
        int below = AutomationParams.getInt(spec.params, "levelBelow", 0);
        if (below <= 0) return true;
        return event.getInt("prevLevel") > below && event.getInt("level") <= below;
    }
}
