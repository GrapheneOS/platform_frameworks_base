package com.android.server.automation.trigger;

import android.app.AlarmManager;
import android.app.PendingIntent;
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
import android.util.Slog;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Fires at a time of day using exact alarms (works in Doze).
 * Params: "at" minutes since midnight (entered as HH:MM); "daysMask" bitmask,
 * bit0 = Sunday ... bit6 = Saturday (default 127 = every day).
 */
public class AutomationTimeTriggerMonitor extends AutomationTriggerMonitor {
    private static final String TAG = "AutomationTimeTrigger";
    private static final String ACTION_ALARM = "com.android.server.automation.ACTION_TIME_TRIGGER";

    private Context mContext;
    private Handler mHandler;
    private Listener mListener;
    private AlarmManager mAlarmManager;
    private PendingIntent mPending;
    private BroadcastReceiver mReceiver;
    private List<AutomationTriggerSpec> mSpecs = new ArrayList<>();
    private long mNextFire;

    @Override public String getType() { return AutomationTypes.TRIGGER_TIME; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("At a time of day").setCategory("Time")
                .addMinutes("at", "Time (HH:MM)")
                .addInt("daysMask", "Days bitmask (127 = every day)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mHandler = handler;
        mListener = listener;
        mAlarmManager = context.getSystemService(AlarmManager.class);
        Intent i = new Intent(ACTION_ALARM).setPackage("android");
        mPending = PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_IMMUTABLE);
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (ACTION_ALARM.equals(intent.getAction())) {
                    Slog.i(TAG, "Alarm received");
                    fire();
                } else {
                    Slog.i(TAG, "Time or timezone changed: " + intent.getAction());
                    scheduleNext();   // time or timezone changed
                }
            }
        };
        IntentFilter f = new IntentFilter(ACTION_ALARM);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        // ACTION_ALARM is this monitor's own broadcast, not a system one, so the receiver must
        // say whether it is exported (the registration is refused with a SecurityException
        // otherwise, and the monitor never starts). It isn't: only our own alarm sends to it.
        context.registerReceiverForAllUsers(mReceiver, f, null, handler,
                Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onSpecsChanged(List<AutomationTriggerSpec> specs) {
        mSpecs = new ArrayList<>(specs);
        Slog.i(TAG, "Specs changed: " + mSpecs.size() + " time trigger(s)");
        if (mAlarmManager != null) scheduleNext();
    }

    private void fire() {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(mNextFire > 0 ? mNextFire : System.currentTimeMillis());
        Bundle e = new Bundle();
        e.putInt("minuteOfDay", c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE));
        e.putInt("dayOfWeek", c.get(Calendar.DAY_OF_WEEK));   // 1 = Sunday
        Slog.i(TAG, "Firing for minuteOfDay=" + e.getInt("minuteOfDay")
                + " dayOfWeek=" + e.getInt("dayOfWeek"));
        mListener.onTriggered(getType(), e);
        scheduleNext();
    }

    private void scheduleNext() {
        long now = System.currentTimeMillis();
        long best = Long.MAX_VALUE;
        for (AutomationTriggerSpec s : mSpecs) {
            long t = nextOccurrence(s, now);
            if (t > 0 && t < best) best = t;
        }
        if (best == Long.MAX_VALUE) {
            // Nothing to arm: no spec, or none with a valid "at" (0..1439 minutes) and a day.
            Slog.w(TAG, "No valid time trigger to arm among " + mSpecs.size() + " spec(s)");
            mAlarmManager.cancel(mPending);
            mNextFire = 0;
            return;
        }
        mNextFire = best;
        Slog.i(TAG, "Armed for " + new java.util.Date(best));
        mAlarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, mPending);
    }

    private static long nextOccurrence(AutomationTriggerSpec s, long now) {
        int minute = AutomationParams.getInt(s.params, "at", -1);
        if (minute < 0 || minute >= 24 * 60) return -1;
        int mask = AutomationParams.getInt(s.params, "daysMask", 127);
        for (int d = 0; d <= 7; d++) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(now);
            c.add(Calendar.DAY_OF_YEAR, d);
            c.set(Calendar.HOUR_OF_DAY, minute / 60);
            c.set(Calendar.MINUTE, minute % 60);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            boolean dayOk = (mask & (1 << (c.get(Calendar.DAY_OF_WEEK) - 1))) != 0;
            if (dayOk && c.getTimeInMillis() > now) return c.getTimeInMillis();
        }
        return -1;
    }

    @Override
    public void stop() {
        if (mAlarmManager != null && mPending != null) mAlarmManager.cancel(mPending);
        if (mReceiver != null) {
            mContext.unregisterReceiver(mReceiver);
            mReceiver = null;
        }
        mNextFire = 0;
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int at = AutomationParams.getInt(spec.params, "at", -1);
        int mask = AutomationParams.getInt(spec.params, "daysMask", 127);
        int day = event.getInt("dayOfWeek", 1);
        return at == event.getInt("minuteOfDay", -2) && (mask & (1 << (day - 1))) != 0;
    }
}
