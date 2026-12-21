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

package com.android.systemui.graphiumglass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.provider.Settings
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.res.R
import javax.inject.Inject

/**
 * The safety net of Graphium Glass: if SystemUI starts three times within a few minutes while glass
 * is on, glass is switched off and a notification says so. Rescue from a computer:
 * `adb shell settings put global graphium_glass_style 0`.
 */
@SysUISingleton
class GraphiumGlassCrashGuard
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
) : CoreStartable {

    override fun start() {
        val resolver = context.contentResolver
        val now = System.currentTimeMillis()
        val recent =
            (Settings.Global.getString(resolver, KEY_STARTS) ?: "")
                .split(',')
                .mapNotNull { it.toLongOrNull() }
                .filter { now - it in 0..WINDOW_MS } + now
        Settings.Global.putString(resolver, KEY_STARTS, recent.joinToString(","))

        val style = Settings.Global.getInt(resolver, KEY_STYLE, STYLE_DEFAULT)
        if (recent.size >= LIMIT && style != STYLE_OFF) {
            Settings.Global.putInt(resolver, KEY_STYLE, STYLE_OFF)
            Settings.Global.putString(resolver, KEY_STARTS, "")
            tell()
        }
        // Running for a while is a good start: forget the earlier starts.
        handler.postDelayed(
            { Settings.Global.putString(resolver, KEY_STARTS, "") },
            STABLE_AFTER_MS,
        )
    }

    private fun tell() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.graphium_glass_guard_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_qs_glass_clear)
                .setContentTitle(context.getString(R.string.graphium_glass_guard_title))
                .setContentText(context.getString(R.string.graphium_glass_guard_text))
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val KEY_STYLE = "graphium_glass_style"
        const val KEY_STARTS = "graphium_glass_starts"
        const val STYLE_OFF = 0
        const val STYLE_DEFAULT = 2
        const val LIMIT = 3
        const val WINDOW_MS = 5 * 60 * 1000L
        const val STABLE_AFTER_MS = 10 * 60 * 1000L
        const val CHANNEL = "graphium_glass"
        const val NOTIFICATION_ID = 0x61a55
    }
}
