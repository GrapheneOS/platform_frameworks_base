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
package com.android.systemui.qs.tiles;

import android.content.Context;
import android.net.Uri;
import android.provider.Settings;

/**
 * Whether lockdown mode (the power button double press action that turns radios, sensors and
 * location off) is on. GestureLauncherService records it per user in a Settings.Secure value:
 * bit 16 is set while lockdown mode is on. The Quick Settings tile, the status bar icon and the
 * lock screen text all read it from here.
 */
public final class LockdownModeState {
    public static final String SETTING = "double_tap_power_lockdown_state";
    private static final int ACTIVE_BIT = 1 << 16;

    /** Sent to system_server (GestureLauncherService) to switch lockdown mode on or off. */
    public static final String ACTION_TOGGLE = "com.android.server.action.TOGGLE_LOCKDOWN_MODE";

    private LockdownModeState() {}

    public static Uri uri() {
        return Settings.Secure.getUriFor(SETTING);
    }

    public static boolean isActive(Context context, int userId) {
        return (Settings.Secure.getIntForUser(context.getContentResolver(), SETTING, 0, userId)
                & ACTIVE_BIT) != 0;
    }
}
