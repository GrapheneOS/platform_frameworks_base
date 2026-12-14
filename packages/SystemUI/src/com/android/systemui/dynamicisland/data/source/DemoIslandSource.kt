/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.dynamicisland.data.source

import android.content.Context
import android.os.SystemClock
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandActionStyle
import com.android.systemui.dynamicisland.domain.model.IslandContent
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Fake contents for testing the island with `adb shell cmd statusbar island demo <type>`. Only
 * reachable through the debug shell command, which does nothing on user builds.
 */
@SysUISingleton
class DemoIslandSource @Inject constructor(private val context: Context) : IslandSource {
    private val contents = MutableStateFlow<Map<IslandSourceType, IslandContent>>(emptyMap())

    override val content: Flow<List<IslandContent>> = contents.map { it.values.toList() }

    fun show(type: IslandSourceType) {
        val now = SystemClock.elapsedRealtime()
        val c =
            when (type) {
                IslandSourceType.CALLS ->
                    IslandContent(
                        "demo-call", type, 110, "Alex Morgan", "Incoming call",
                        icon = icon(android.R.drawable.ic_menu_call), opensFully = true,
                        actions = listOf(
                            IslandAction(
                                "Decline",
                                icon(com.android.internal.R.drawable.ic_call_decline),
                                IslandActionStyle.Negative,
                            ) { hide(type) },
                            IslandAction(
                                "Answer",
                                icon(com.android.internal.R.drawable.ic_call_answer),
                                IslandActionStyle.Positive,
                            ) { hide(type) },
                        ),
                    )
                IslandSourceType.MEDIA ->
                    IslandContent(
                        "demo-media", type, 50, "Demo track", "Demo artist",
                        icon = icon(android.R.drawable.ic_media_play), progress = 0.4f,
                        animation = IslandAnimation.Music,
                        longRunning = true,
                        actions = listOf(
                            action("Previous", android.R.drawable.ic_media_previous) {},
                            action("Pause", android.R.drawable.ic_media_pause) {},
                            action("Next", android.R.drawable.ic_media_next) {},
                        ),
                    )
                IslandSourceType.TIMER_ALARM ->
                    IslandContent(
                        "demo-timer", type, 80, "Timer", "Kitchen",
                        icon = icon(android.R.drawable.ic_lock_idle_alarm),
                        chronometerBase = now + 5 * 60_000L, countDown = true,
                        actions = listOf(action("Stop", android.R.drawable.ic_menu_close_clear_cancel) {
                            hide(type)
                        }),
                    )
                IslandSourceType.CHARGING ->
                    IslandContent(
                        "demo-charging", type, 30, "Charging", "82%",
                        icon = icon(android.R.drawable.ic_lock_idle_charging), progress = 0.82f,
                        animation = IslandAnimation.Charging, shortLabel = "82%",
                    )
                IslandSourceType.PRIVACY_RECORDING ->
                    IslandContent(
                        "demo-recording", type, 90, "Screen recording", "Tap to stop",
                        icon = icon(android.R.drawable.ic_menu_camera), chronometerBase = now,
                    )
                IslandSourceType.NOTIFICATIONS ->
                    IslandContent(
                        "demo-notification", type, 35, "Downloading update.zip", "42% · 3 min left",
                        icon = icon(android.R.drawable.stat_sys_download), progress = 0.42f,
                        shortLabel = "42%",
                        actions = listOf(
                            action("Pause", android.R.drawable.ic_media_pause) {},
                            action("Cancel", android.R.drawable.ic_menu_close_clear_cancel) {
                                hide(type)
                            },
                        ),
                    )
                IslandSourceType.CONNECTIVITY ->
                    IslandContent(
                        "demo-hotspot", type, 20, "Hotspot", "2 devices connected",
                        icon = icon(com.android.systemui.res.R.drawable.ic_hotspot),
                        actions = listOf(
                            IslandAction("Turn off", null) { hide(type) },
                        ),
                    )
            }
        contents.value = contents.value + (type to c)
    }

    fun hide(type: IslandSourceType) {
        contents.value = contents.value - type
    }

    fun clear() {
        contents.value = emptyMap()
    }

    private fun icon(res: Int) = context.getDrawable(res)

    private fun action(label: String, res: Int, onClick: () -> Unit) =
        IslandAction(label, icon(res), onClick = onClick)
}
