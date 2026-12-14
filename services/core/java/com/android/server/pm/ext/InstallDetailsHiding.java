package com.android.server.pm.ext;

import android.content.Context;
import android.ext.settings.ExtSettings;
import android.os.Handler;

/**
 * GraphiumOS: when enabled, regular apps see placeholder install and update times, and no
 * installer, for other apps. This prevents using them to fingerprint the device or to link
 * profiles (e.g. the same app installed at the same time in several profiles).
 * The values seen by system apps, and by an app for itself, are unchanged.
 */
public final class InstallDetailsHiding {
    // 2009-01-01T00:00:00Z
    public static final long PLACEHOLDER_TIME = 1230768000000L;

    private static volatile boolean enabled;

    public static void init(Context ctx, Handler handler) {
        enabled = ExtSettings.HIDE_OTHER_APPS_INSTALL_DETAILS.get(ctx);
        ExtSettings.HIDE_OTHER_APPS_INSTALL_DETAILS.registerObserver(ctx, handler,
                setting -> enabled = setting.get(ctx));
    }

    public static boolean isEnabled() {
        return enabled;
    }

    private InstallDetailsHiding() {}
}
