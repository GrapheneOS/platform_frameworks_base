package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;

/**
 * Base class for triggers driven by one broadcast receiver. Subclasses give the filter and
 * turn each intent into an event Bundle (or null to ignore it). The initial sticky intent
 * delivered at registration is passed to {@link #onInitialState} instead of firing.
 *
 * Most subclasses report an on/off state in the event key "on" and take the param
 * "state" (0 any change, 1 turned on, 2 turned off); {@link #matchOnOff} handles that.
 */
public abstract class AutomationBroadcastTriggerMonitor extends AutomationTriggerMonitor {
    protected Context mContext;
    protected Handler mHandler;
    private BroadcastReceiver mReceiver;

    protected abstract IntentFilter getFilter();

    /** Returns the event to fire for this intent, or null to ignore it. */
    protected abstract Bundle toEvent(Context context, Intent intent);

    /** Called with the sticky intent delivered at registration (if any). */
    protected void onInitialState(Context context, Intent intent) {}

    /** Called once after the receiver is registered. */
    protected void onStarted(Context context) {}

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mHandler = handler;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (isInitialStickyBroadcast()) {
                    onInitialState(c, intent);
                    return;
                }
                Bundle e = toEvent(c, intent);
                if (e != null) listener.onTriggered(getType(), e);
            }
        };
        context.registerReceiverForAllUsers(mReceiver, getFilter(), null, handler);
        onStarted(context);
    }

    @Override
    public void stop() {
        if (mReceiver != null) {
            mContext.unregisterReceiver(mReceiver);
            mReceiver = null;
        }
    }

    /** Event with key "on". */
    protected static Bundle onOffEvent(boolean on) {
        Bundle e = new Bundle();
        e.putBoolean("on", on);
        return e;
    }

    /** Param "state": 0 any change, 1 turned on, 2 turned off. */
    static boolean matchOnOff(AutomationTriggerSpec spec, Bundle event) {
        int state = AutomationParams.getInt(spec.params, "state", 0);
        boolean on = event.getBoolean("on");
        return state == 0 || (state == 1 && on) || (state == 2 && !on);
    }
}
