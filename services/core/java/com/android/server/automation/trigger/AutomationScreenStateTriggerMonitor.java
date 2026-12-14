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

/** Fires when the screen turns on or off. Param "state": 0 any, 1 on, 2 off. */
public class AutomationScreenStateTriggerMonitor extends AutomationTriggerMonitor {
    private Context mContext;
    private BroadcastReceiver mReceiver;

    @Override public String getType() { return AutomationTypes.TRIGGER_SCREEN_STATE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Screen turns on/off").setCategory("Device")
                .addEnum("state", "When", "Any change", "Screen on", "Screen off")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                Bundle e = new Bundle();
                e.putBoolean("on", Intent.ACTION_SCREEN_ON.equals(intent.getAction()));
                listener.onTriggered(getType(), e);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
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
        boolean on = event.getBoolean("on");
        return state == 0 || (state == 1 && on) || (state == 2 && !on);
    }
}
