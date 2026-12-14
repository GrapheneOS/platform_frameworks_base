/*
 * Copyright (C) 2026 GraphiumOS
 * SPDX-License-Identifier: Apache-2.0
 */

package android.ext.settings.app;

import android.annotation.Hide;
import android.annotation.Nullable;
import android.content.Context;
import android.ext.settings.ExtSettings;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;

/**
 * The time zone chosen for each app, stored in one small per-user setting
 * ({@link ExtSettings#APP_TIME_ZONES}) as {@code package=zoneId;package=zoneId}. It applies to an
 * app that has the per-app time zone switch on; without an entry that is {@link #DEFAULT}.
 */
@Hide
public final class AppTimeZones {
    /** The zone of an app with the switch on and no chosen zone. */
    public static final String DEFAULT = "UTC";

    private static final String ENTRY_SEPARATOR = ";";
    private static final String KEY_SEPARATOR = "=";

    private AppTimeZones() {}

    /** The zone ID chosen for the package, or null if none was. */
    @Nullable
    public static String get(Context ctx, int userId, String pkg) {
        return parse(ExtSettings.APP_TIME_ZONES.get(ctx, userId)).get(pkg);
    }

    /** The time zone to use for the package: the chosen one, else {@link #DEFAULT}. */
    public static TimeZone getTimeZone(Context ctx, int userId, String pkg) {
        String id = get(ctx, userId, pkg);
        TimeZone tz = id == null ? null : toTimeZone(id);
        return tz != null ? tz : TimeZone.getTimeZone(DEFAULT);
    }

    /** Sets (or, with null, clears) the zone of the package for the context's user. */
    public static boolean put(Context ctx, String pkg, @Nullable String zoneId) {
        if (zoneId != null && toTimeZone(zoneId) == null) {
            throw new IllegalArgumentException("invalid time zone " + zoneId);
        }
        Map<String, String> map = parse(ExtSettings.APP_TIME_ZONES.get(ctx));
        if (zoneId == null) {
            map.remove(pkg);
        } else {
            map.put(pkg, zoneId);
        }
        return ExtSettings.APP_TIME_ZONES.put(ctx, serialize(map));
    }

    /** The zone for an ID such as "UTC", "America/New_York" or "GMT+05:30", or null if invalid. */
    @Nullable
    static TimeZone toTimeZone(String id) {
        try {
            return TimeZone.getTimeZone(ZoneId.of(id));
        } catch (DateTimeException e) {
            return null;
        }
    }

    static Map<String, String> parse(String value) {
        Map<String, String> map = new LinkedHashMap<>();
        if (value == null || value.isEmpty()) {
            return map;
        }
        for (String entry : value.split(ENTRY_SEPARATOR)) {
            int i = entry.indexOf(KEY_SEPARATOR);
            if (i <= 0 || i == entry.length() - 1) {
                continue;
            }
            String id = entry.substring(i + 1);
            if (toTimeZone(id) != null) {
                map.put(entry.substring(0, i), id);
            }
        }
        return map;
    }

    static String serialize(Map<String, String> map) {
        var sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() != 0) {
                sb.append(ENTRY_SEPARATOR);
            }
            sb.append(e.getKey()).append(KEY_SEPARATOR).append(e.getValue());
        }
        return sb.toString();
    }
}
