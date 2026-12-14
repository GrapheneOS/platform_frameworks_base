/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.power;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.ext.power.BatteryChargeLimit;
import android.icu.text.NumberFormat;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.UserHandle;
import android.text.format.DateFormat;
import android.util.Log;

import com.android.systemui.BootReceiver;
import com.android.systemui.CoreStartable;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.res.R;

import java.util.Date;

import javax.inject.Inject;

/**
 * "Until the first alarm" charging: when the phone is plugged in while that mode is selected,
 * says so in a notification with a "Charge now" button. The button skips the mode for this time
 * only and charges to 80% or 100% (the "skip level" setting); unplugging goes back to the mode.
 * Also handles one-time "Charge to 100% once" bypass requests from Settings, Dynamic Island, or
 * Quick Settings, and stays in sync with live mode, skip-level, and alarm changes while plugged in.
 */
@SysUISingleton
public class ChargeModeController implements CoreStartable {
    private static final String TAG = "ChargeModeController";

    private static final String CHANNEL_ID = "charge_until_alarm";
    private static final int NOTIFICATION_ID = 0x75b1;
    static final String ACTION_CHARGE_NOW = "com.android.systemui.power.ACTION_CHARGE_NOW";
    public static final String ACTION_CHARGE_FULL_ONCE =
            "com.android.systemui.power.ACTION_CHARGE_FULL_ONCE";
    public static final String ACTION_BYPASS_STATE_CHANGED =
            "com.android.systemui.power.ACTION_BYPASS_STATE_CHANGED";
    public static final String EXTRA_BYPASS = "bypass";

    private final Context mContext;
    private final BroadcastDispatcher mBroadcastDispatcher;
    private final Handler mHandler;
    private boolean mBypassedForCurrentCharge;

    @Inject
    public ChargeModeController(Context context, BroadcastDispatcher broadcastDispatcher,
            @Main Handler handler) {
        mContext = context;
        mBroadcastDispatcher = broadcastDispatcher;
        mHandler = handler;
    }

    @Override
    public void start() {
        if (!BatteryChargeLimit.isGoogleDevice()) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        mBroadcastDispatcher.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (Intent.ACTION_POWER_CONNECTED.equals(action)) {
                    onPluggedIn();
                } else if (Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                    onUnplugged();
                } else if (AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(action)) {
                    onSettingOrAlarmChanged();
                }
            }
        }, filter, null, UserHandle.ALL);

        // Listen for "Charge to 100% once" requests from Settings or Dynamic Island.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (ACTION_CHARGE_FULL_ONCE.equals(intent.getAction())) {
                    triggerFullChargeOnce();
                }
            }
        }, new IntentFilter(ACTION_CHARGE_FULL_ONCE), Manifest.permission.DEVICE_POWER, mHandler,
                Context.RECEIVER_EXPORTED);

        // React live when user changes charging mode or skip level in Settings while plugged in.
        BatteryChargeLimit.getModeSetting().registerObserver(mContext, mHandler, setting -> {
            mBypassedForCurrentCharge = false;
            notifyBypassState(false);
            onSettingOrAlarmChanged();
        });
        BatteryChargeLimit.getSkipLevelSetting().registerObserver(mContext, mHandler,
                setting -> onSettingOrAlarmChanged());

        if (isPluggedIn()
                && BatteryChargeLimit.getMode(mContext) == BatteryChargeLimit.MODE_UNTIL_ALARM) {
            showNotification();
        }
    }

    private NotificationManager notificationManager() {
        return mContext.getSystemService(NotificationManager.class);
    }

    private boolean isPluggedIn() {
        Intent battery = mContext.registerReceiver(null,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private void onPluggedIn() {
        mBypassedForCurrentCharge = false;
        notifyBypassState(false);
        if (BatteryChargeLimit.getMode(mContext) != BatteryChargeLimit.MODE_UNTIL_ALARM) {
            return;
        }
        // a previous "Charge now" was undone by unplugging, make sure the mode is active again
        BootReceiver.setChargingPolicy(BootReceiver.policyFor(BatteryChargeLimit.MODE_UNTIL_ALARM));
        showNotification();
    }

    private void onUnplugged() {
        mBypassedForCurrentCharge = false;
        notifyBypassState(false);
        notificationManager().cancelAsUser(TAG, NOTIFICATION_ID, UserHandle.ALL);
        if (BatteryChargeLimit.isOptimizationEnabled(mContext)) {
            BootReceiver.setChargingPolicy(BootReceiver.policyFor(BatteryChargeLimit.getMode(mContext)));
        }
    }

    private void onSettingOrAlarmChanged() {
        if (isPluggedIn()
                && !mBypassedForCurrentCharge
                && BatteryChargeLimit.getMode(mContext) == BatteryChargeLimit.MODE_UNTIL_ALARM) {
            showNotification();
        } else {
            notificationManager().cancelAsUser(TAG, NOTIFICATION_ID, UserHandle.ALL);
        }
    }

    private void triggerFullChargeOnce() {
        if (!BatteryChargeLimit.isOptimizationEnabled(mContext)) {
            return;
        }
        if (BootReceiver.setChargingPolicy(BootReceiver.policyFor(BatteryChargeLimit.MODE_FULL))) {
            mBypassedForCurrentCharge = true;
            notificationManager().cancelAsUser(TAG, NOTIFICATION_ID, UserHandle.ALL);
            notifyBypassState(true);
            Log.d(TAG, "charge full once activated until unplugged");
        }
    }

    private void notifyBypassState(boolean bypassed) {
        Intent i = new Intent(ACTION_BYPASS_STATE_CHANGED)
                .setPackage(mContext.getPackageName())
                .putExtra(EXTRA_BYPASS, bypassed);
        mContext.sendBroadcastAsUser(i, UserHandle.SYSTEM);
    }

    private void showNotification() {
        NotificationManager nm = notificationManager();
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                mContext.getString(R.string.charge_until_alarm_channel),
                NotificationManager.IMPORTANCE_LOW));

        int level = BatteryChargeLimit.getSkipLevelSetting().get(mContext);
        String levelText = NumberFormat.getPercentInstance().format(level / 100f);

        String text;
        AlarmManager.AlarmClockInfo next = mContext.getSystemService(AlarmManager.class)
                .getNextAlarmClock();
        if (next != null) {
            String time = DateFormat.getTimeFormat(mContext).format(new Date(next.getTriggerTime()));
            text = mContext.getString(R.string.charge_until_alarm_text, time);
        } else {
            text = mContext.getString(R.string.charge_until_alarm_text_no_alarm);
        }

        Intent charge = new Intent(ACTION_CHARGE_NOW)
                .setComponent(new ComponentName(mContext, ChargeNowReceiver.class));
        PendingIntent chargePi = PendingIntent.getBroadcastAsUser(mContext, 0, charge,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT, UserHandle.SYSTEM);

        Notification n = new Notification.Builder(mContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_charge_full)
                .setContentTitle(mContext.getString(R.string.charge_until_alarm_title))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .addAction(new Notification.Action.Builder(null,
                        mContext.getString(R.string.charge_until_alarm_charge_now, levelText),
                        chargePi).build())
                .build();
        nm.notifyAsUser(TAG, NOTIFICATION_ID, n, UserHandle.ALL);
        Log.d(TAG, "plugged in with \"until the first alarm\"");
    }

    /** The "Charge now" button: skips "until the first alarm" until the charger is unplugged. */
    public static class ChargeNowReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!ACTION_CHARGE_NOW.equals(intent.getAction())) {
                return;
            }
            int level = BatteryChargeLimit.getSkipLevelSetting().get(context);
            int policy = level >= 100
                    ? BootReceiver.policyFor(BatteryChargeLimit.MODE_FULL)
                    : BootReceiver.policyFor(BatteryChargeLimit.MODE_LIMIT);
            Log.d(TAG, "charge now: level " + level + ", policy " + policy);
            BootReceiver.setChargingPolicy(policy);
            context.getSystemService(NotificationManager.class)
                    .cancelAsUser(TAG, NOTIFICATION_ID, UserHandle.ALL);
            if (level >= 100) {
                Intent sync = new Intent(ACTION_BYPASS_STATE_CHANGED)
                        .setPackage(context.getPackageName())
                        .putExtra(EXTRA_BYPASS, true);
                context.sendBroadcastAsUser(sync, UserHandle.SYSTEM);
            }
        }
    }
}
