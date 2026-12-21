/*
 * Copyright (C) 2020 The Android Open Source Project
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
 * limitations under the License
 */

package com.android.systemui.shared.system;

import static android.view.CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED;

import static com.android.systemui.Flags.blurOnMoreSurfaces;
import static com.android.systemui.Flags.dualShade;
import static com.android.systemui.Flags.enableLockscreenBlur;
import static com.android.systemui.Flags.lockscreenBlurForNotifications;

import android.app.ActivityManager;
import android.app.ActivityThread;
import android.app.Application;
import android.content.res.Resources;
import android.os.SystemProperties;
import android.provider.Settings;

public abstract class BlurUtils {

    private static final boolean sIsBlurExpansionEnabledOnDevice = Resources.getSystem().getBoolean(
            com.android.internal.R.bool.config_enableBlurExpansion);

    /**
     * If this device can render blurs.
     *
     * @return {@code true} when supported.
     */
    public static boolean supportsBlursOnWindows() {
        return CROSS_WINDOW_BLUR_SUPPORTED && ActivityManager.isHighEndGfx()
                && !SystemProperties.getBoolean("persist.sysui.disableBlur", false);
    }

    /**
     * Graphium Glass: Frosted or Clear on turns the blur of the volume panel, power menu, lock
     * screen and its notifications on, also where the device or the build flags leave it off.
     */
    public static boolean isGlassOn() {
        final Application app = ActivityThread.currentApplication();
        return app != null && supportsBlursOnWindows()
                && Settings.Global.getInt(app.getContentResolver(), "graphium_glass_style", 2)
                        != 0
                && Settings.Global.getInt(app.getContentResolver(),
                        "graphium_glass_system_surfaces", 1) != 0;
    }

    public static boolean isVolumeAndPowerBlurEnabled() {
        return (blurOnMoreSurfaces() && sIsBlurExpansionEnabledOnDevice) || isGlassOn();
    }

    public static boolean isLockscreenBlurEnabled() {
        return (enableLockscreenBlur() && sIsBlurExpansionEnabledOnDevice) || isGlassOn();
    }

    public static boolean isLockscreenBlurForNotificationsEnabled() {
        return ((lockscreenBlurForNotifications() && sIsBlurExpansionEnabledOnDevice)
                    || isGlassOn())
                // TODO(b/556213857): we're disabling notification blur for dual shade
                // until we fix the bugs with mKeyguard state when that
                // flag is enabled
                && !dualShade();
    }
}
