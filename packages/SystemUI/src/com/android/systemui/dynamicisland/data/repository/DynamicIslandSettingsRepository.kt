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

package com.android.systemui.dynamicisland.data.repository

import android.os.Build
import android.provider.Settings
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.shared.settings.data.repository.SecureSettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** What the GraphiumOS Dynamic Island can show; each has its own switch in Settings. */
enum class IslandSourceType(val settingKey: String) {
    CALLS(Settings.Secure.DYNAMIC_ISLAND_CALLS),
    MEDIA(Settings.Secure.DYNAMIC_ISLAND_MEDIA),
    TIMER_ALARM(Settings.Secure.DYNAMIC_ISLAND_TIMER_ALARM),
    CHARGING(Settings.Secure.DYNAMIC_ISLAND_CHARGING),
    PRIVACY_RECORDING(Settings.Secure.DYNAMIC_ISLAND_PRIVACY_RECORDING),
    NOTIFICATIONS(Settings.Secure.DYNAMIC_ISLAND_NOTIFICATIONS),
    CONNECTIVITY(Settings.Secure.DYNAMIC_ISLAND_CONNECTIVITY),
}

/** How the island looks and moves; each value is set in Settings. */
data class IslandAppearance(
    /** 0 (calm) to 100 (very bouncy). */
    val animation: Int = 70,
    /** Percent of the normal width, 70 to 140. */
    val widthPercent: Int = 100,
    /** Percent of the status bar height, 80 to 140. */
    val heightPercent: Int = 100,
    /** Percent of the screen width from the middle, -30 to 30. */
    val offsetXPercent: Int = 0,
    /** dp down from the top, 0 to 48. */
    val offsetYDp: Int = 0,
    /** Corner radius of the opened card in dp. */
    val cornerDp: Int = DEFAULT_CORNER_DP,
) {
    companion object {
        const val DEFAULT_CORNER_DP = 48
    }
}

/**
 * The Dynamic Island switches of the current user: the master switch (on by default) and one
 * switch per source (on by default). Backed by [Settings.Secure].
 */
@SysUISingleton
class DynamicIslandSettingsRepository
@Inject
constructor(private val secureSettings: SecureSettingsRepository) {

    /**
     * Turns the island on for testing, since only Settings may write the real switch. Only has an
     * effect on debuggable builds.
     */
    private val forceEnabled = MutableStateFlow(false)

    /** Whether the Dynamic Island is on at all. */
    val isEnabled: Flow<Boolean> =
        combine(
            secureSettings.boolSetting(Settings.Secure.DYNAMIC_ISLAND_ENABLED, defaultValue = true),
            forceEnabled,
        ) { setting, forced ->
            setting || (forced && Build.IS_DEBUGGABLE)
        }

    /** Changes each time Settings asks for a preview of the island. */
    val previewTrigger: Flow<Int> = secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_PREVIEW, 0)

    /** For the debug shell command: replaces the appearance, to try values without Settings. */
    private val appearanceOverride = MutableStateFlow<IslandAppearance?>(null)

    fun setAppearanceOverride(appearance: IslandAppearance?) {
        appearanceOverride.value = if (Build.IS_DEBUGGABLE) appearance else null
    }

    /** For the debug shell command: the opened card's corner radius in dp, or null for the default. */
    private val cornerOverride = MutableStateFlow<Int?>(null)

    fun setCornerOverride(cornerDp: Int?) {
        cornerOverride.value = if (Build.IS_DEBUGGABLE) cornerDp else null
    }

    /** How the island looks and moves. */
    val appearance: Flow<IslandAppearance> =
        combine(
            combine(
                secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_ANIMATION, 70),
                secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_WIDTH, 100),
                secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_HEIGHT, 100),
                secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_OFFSET_X, 0),
                secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_OFFSET_Y, 0),
            ) { animation, width, height, x, y ->
                IslandAppearance(
                    animation = animation.coerceIn(0, 100),
                    widthPercent = width.coerceIn(70, 140),
                    heightPercent = height.coerceIn(80, 140),
                    offsetXPercent = x.coerceIn(-30, 30),
                    offsetYDp = y.coerceIn(0, 48),
                )
            },
            appearanceOverride,
        ) { fromSettings, override ->
            override ?: fromSettings
        }
            .combine(cornerOverride) { appearance, corner ->
                if (corner == null) appearance else appearance.copy(cornerDp = corner)
            }

    /** For the debug shell command: forces the master switch on. */
    fun setForceEnabled(force: Boolean) {
        forceEnabled.value = force
    }

    /** How long transient alerts stay visible, in ms (2–10 s, default 4 s). */
    val transientMs: Flow<Long> =
        secureSettings.intSetting(Settings.Secure.DYNAMIC_ISLAND_TRANSIENT_SEC, 4).map { sec ->
            sec.coerceIn(2, 10) * 1_000L
        }

    /** Whether [source] may show in the island (the master switch is separate). */
    fun isSourceEnabled(source: IslandSourceType): Flow<Boolean> =
        secureSettings.boolSetting(source.settingKey, defaultValue = true)
}
