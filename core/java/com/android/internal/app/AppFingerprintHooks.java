package com.android.internal.app;

import android.annotation.Nullable;
import android.content.Context;
import android.content.Intent;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.ext.settings.ExtSettings;
import android.database.ContentObserver;
import android.ext.settings.app.AppTimeZones;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.TimeZone;

/**
 * App-side anti-fingerprinting hooks, enabled per app in Settings > Apps.
 *
 * <ul>
 * <li>Battery: the app sees a fixed battery state (80%, not charging) in ACTION_BATTERY_CHANGED
 * broadcasts and from {@link BatteryManager}.</li>
 * <li>Time zone: the app's default time zone is the one chosen for it in Settings (UTC unless
 * another one was chosen, see {@link AppTimeZones}).</li>
 * </ul>
 *
 * These are best-effort: they apply to Java APIs in the app's own process. Native code that reads
 * the time zone system property directly isn't covered.
 */
public class AppFingerprintHooks {
    private static volatile boolean spoofBattery;
    private static volatile TimeZone timeZoneOverride;
    private static boolean observingTimeZones;

    static final int SPOOFED_LEVEL = 80;
    static final int SPOOFED_SCALE = 100;

    /** Called from ActivityThreadHooks whenever the app's GosPackageState is (re)loaded. */
    public static void update(Context ctx, @Nullable GosPackageState ps) {
        if (ctx == null || ctx.getApplicationInfo().isSystemApp()) {
            return;
        }
        spoofBattery = isOn(ps, GosPackageStateFlag.SPOOF_BATTERY_STATE_NON_DEFAULT,
                GosPackageStateFlag.SPOOF_BATTERY_STATE,
                ExtSettings.SPOOF_BATTERY_STATE_BY_DEFAULT.get(ctx));
        boolean override = isOn(ps, GosPackageStateFlag.USE_UTC_TIME_ZONE_NON_DEFAULT,
                GosPackageStateFlag.USE_UTC_TIME_ZONE,
                ExtSettings.USE_UTC_TIME_ZONE_BY_DEFAULT.get(ctx));
        TimeZone tz = null;
        if (override) {
            try {
                tz = AppTimeZones.getTimeZone(ctx, ctx.getUserId(), ctx.getPackageName());
            } catch (RuntimeException e) {
                // setting not readable: the default, UTC
                tz = TimeZone.getTimeZone(AppTimeZones.DEFAULT);
            }
            observeTimeZoneSetting(ctx, ps);
        }
        boolean changed = !java.util.Objects.equals(tz, timeZoneOverride);
        timeZoneOverride = tz;
        if (tz != null || changed) {
            TimeZone.setDefault(getDefaultTimeZoneOverride());
        }
    }

    /** Applies a new time zone chosen in Settings while the app is running. */
    private static void observeTimeZoneSetting(Context ctx, GosPackageState ps) {
        synchronized (AppFingerprintHooks.class) {
            if (observingTimeZones) {
                return;
            }
            observingTimeZones = true;
        }
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        appCtx.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.APP_TIME_ZONES),
                false, new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        update(appCtx, ps);
                    }
                });
    }

    // the app's own choice wins, otherwise the global default applies
    private static boolean isOn(@Nullable GosPackageState ps, int nonDefaultFlag, int flag,
            boolean globalDefault) {
        return ps != null && ps.hasFlag(nonDefaultFlag) ? ps.hasFlag(flag) : globalDefault;
    }

    /**
     * The time zone to use instead of the system one, or null for the system time zone.
     * Used by ActivityThread when the system time zone changes.
     */
    @Nullable
    public static TimeZone getDefaultTimeZoneOverride() {
        TimeZone tz = timeZoneOverride;
        // a copy: TimeZone objects are mutable and the default one may be changed by the app
        return tz == null ? null : (TimeZone) tz.clone();
    }

    public static boolean isBatterySpoofingEnabled() {
        return spoofBattery;
    }

    /** Replaces the battery state in an ACTION_BATTERY_CHANGED intent, in place. */
    public static void maybeSpoofBatteryIntent(@Nullable Intent intent) {
        if (!spoofBattery || intent == null
                || !Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            return;
        }
        var extras = new Bundle();
        extras.putBoolean(BatteryManager.EXTRA_PRESENT, true);
        extras.putInt(BatteryManager.EXTRA_LEVEL, SPOOFED_LEVEL);
        extras.putInt(BatteryManager.EXTRA_SCALE, SPOOFED_SCALE);
        extras.putInt(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING);
        extras.putInt(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD);
        extras.putInt(BatteryManager.EXTRA_PLUGGED, 0);
        extras.putInt(BatteryManager.EXTRA_VOLTAGE, 3900);
        extras.putInt(BatteryManager.EXTRA_TEMPERATURE, 250);
        extras.putString(BatteryManager.EXTRA_TECHNOLOGY, "Li-ion");
        extras.putBoolean(BatteryManager.EXTRA_BATTERY_LOW, false);
        // replacing all extras drops the ones that aren't spoofed, e.g. cycle count
        intent.replaceExtras(extras);
    }

    /**
     * Returns the spoofed value of a BatteryManager property, or Long.MIN_VALUE ("not supported")
     * for properties that would otherwise reveal device-specific values.
     */
    public static long getSpoofedBatteryProperty(int id) {
        return switch (id) {
            case BatteryManager.BATTERY_PROPERTY_CAPACITY -> SPOOFED_LEVEL;
            case BatteryManager.BATTERY_PROPERTY_STATUS -> BatteryManager.BATTERY_STATUS_DISCHARGING;
            default -> Long.MIN_VALUE;
        };
    }

    private AppFingerprintHooks() {}
}
