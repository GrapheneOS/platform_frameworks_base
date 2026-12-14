package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;

/** Fires when a wired headset is plugged or unplugged. Param "state": 0 any, 1 plugged, 2 unplugged. */
public class AutomationHeadsetTriggerMonitor extends AutomationTriggerMonitor {
    private Context mContext;
    private BroadcastReceiver mReceiver;

    @Override public String getType() { return AutomationTypes.TRIGGER_HEADSET; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Headset plugged/unplugged").setCategory("Device")
                .addEnum("state", "When", "Any change", "Plugged in", "Unplugged")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                Bundle e = new Bundle();
                e.putBoolean("plugged", intent.getIntExtra("state", 0) == 1);
                listener.onTriggered(getType(), e);
            }
        };
        context.registerReceiverForAllUsers(mReceiver,
                new IntentFilter(Intent.ACTION_HEADSET_PLUG), null, handler);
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
        boolean plugged = event.getBoolean("plugged");
        return state == 0 || (state == 1 && plugged) || (state == 2 && !plugged);
    }
}
