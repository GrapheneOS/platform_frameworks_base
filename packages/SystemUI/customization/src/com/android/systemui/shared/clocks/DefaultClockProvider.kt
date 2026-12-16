/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the specific language governing
 * permissions and limitations under the License.
 */
package com.android.systemui.shared.clocks

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.os.Vibrator
import android.view.LayoutInflater
import com.android.systemui.customization.R
import com.android.systemui.customization.clocks.ClockContextImpl
import com.android.systemui.customization.clocks.ClockLogger
import com.android.systemui.customization.clocks.TimeKeeper
import com.android.systemui.customization.clocks.TimeKeeperImpl
import com.android.systemui.customization.clocks.TypefaceCache
import com.android.systemui.plugins.keyguard.ui.clocks.AxisPresetConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAssets
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFontAxis.Companion.merge
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMessageBuffers
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMetadata
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPickerConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockProvider
import com.android.systemui.plugins.keyguard.ui.clocks.ClockProviderEventListener
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import com.android.systemui.shared.clocks.controller.FlexClockController
import com.android.systemui.shared.clocks.controller.FlexClockController.Companion.buildPresetGroup
import com.android.systemui.shared.clocks.controller.FlexClockController.Companion.getDefaultAxes
import com.android.systemui.shared.clocks.graphium.GraphiumClockController
import com.android.systemui.shared.clocks.graphium.GraphiumClockStyle
import com.android.systemui.shared.clocks.graphium.graphiumClockPickerConfig
import java.util.concurrent.Executor

private val TAG = DefaultClockProvider::class.simpleName
const val DEFAULT_CLOCK_ID = "DEFAULT"
const val FLEX_CLOCK_ID = "DIGITAL_CLOCK_FLEX"

/** The setting with the lock screen clock font, Settings.Secure.LOCKSCREEN_CLOCK_FONT. */
const val LOCKSCREEN_CLOCK_FONT_SETTING = "lockscreen_clock_font"

/** Provides the default system clock */
class DefaultClockProvider
@JvmOverloads
constructor(
    val layoutInflater: LayoutInflater,
    val resources: Resources,
    private val vibrator: Vibrator?,
    private val timeKeeperFactory: () -> TimeKeeper = { TimeKeeperImpl() },
) : ClockProvider {
    private var messageBuffers: ClockMessageBuffers? = null
    private lateinit var bgExecutor: Executor

    override fun initialize(
        bgExecutor: Executor,
        buffers: ClockMessageBuffers?,
        eventListener: ClockProviderEventListener,
    ) {
        messageBuffers = buffers
        this.bgExecutor = bgExecutor
    }

    override fun getClocks(): List<ClockMetadata> {
        return listOf(
            ClockMetadata(DEFAULT_CLOCK_ID),
            ClockMetadata(FLEX_CLOCK_ID, isDeprecated = true, replacementTarget = DEFAULT_CLOCK_ID),
        ) + GraphiumClockStyle.values().map { ClockMetadata(it.clockId) }
    }

    override fun createClock(
        ctx: Context,
        settings: ClockSettings,
        assets: ClockAssets?,
    ): ClockController {
        if (getClocks().all { it.clockId != settings.clockId }) {
            throw IllegalArgumentException("${settings.clockId} is unsupported by $TAG")
        }

        GraphiumClockStyle.fromId(settings.clockId)?.let { style ->
            val typeface = chosenClockTypeface(ctx)
            return GraphiumClockController(
                ctx,
                resources,
                style,
                settings.seedColor,
                // These designs need heavy glyphs when the default font is chosen.
                if (typeface == FLEX_TYPEFACE) Typeface.create(FLEX_TYPEFACE, 600, false)
                else typeface,
            )
        }

        val buffers = messageBuffers ?: ClockMessageBuffers(ClockLogger.DEFAULT_MESSAGE_BUFFER)
        val fontAxes = getDefaultAxes(settings).merge(settings.axes)
        val clockSettings = settings.copy(axes = ClockAxisStyle(fontAxes))
        val clockTypeface = chosenClockTypeface(ctx)
        val typefaceCache =
            TypefaceCache<Unit>(buffers.infraMessageBuffer, NUM_CLOCK_FONT_ANIMATION_STEPS) {
                clockTypeface
            }
        return FlexClockController(
            FlexClockContext(
                typefaceCache,
                ClockContextImpl(
                    ctx,
                    resources,
                    clockSettings,
                    buffers.infraMessageBuffer,
                    vibrator,
                    timeKeeperFactory(),
                    ctx.mainExecutor,
                    bgExecutor,
                    isAnimationEnabled = true,
                ),
            ),
            buffers,
        )
    }

    override fun getClockPickerConfig(settings: ClockSettings): ClockPickerConfig {
        if (getClocks().all { it.clockId != settings.clockId }) {
            throw IllegalArgumentException("${settings.clockId} is unsupported by $TAG")
        }

        GraphiumClockStyle.fromId(settings.clockId)?.let {
            return graphiumClockPickerConfig(layoutInflater.context, resources, it)
        }

        val fontAxes = getDefaultAxes(settings).merge(settings.axes)
        return ClockPickerConfig(
            settings.clockId ?: DEFAULT_CLOCK_ID,
            resources.getString(R.string.clock_default_name),
            resources.getString(R.string.clock_default_description),
            resources.getDrawable(R.drawable.clock_default_thumbnail, null),
            isReactiveToTone = true,
            axes = fontAxes,
            presetConfig =
                AxisPresetConfig(
                        listOf(
                            buildPresetGroup(resources, isRound = true),
                            buildPresetGroup(resources, isRound = false),
                        )
                    )
                    .let { cfg -> cfg.copy(current = cfg.findStyle(ClockAxisStyle(fontAxes))) },
        )
    }

    /**
     * "Lock screen clock font" (Graphium > Extra features). The fonts other than the default one
     * have no width or roundness axes, so the clock keeps only its weight changes with them.
     */
    private fun chosenClockTypeface(ctx: Context): Typeface {
        // Any app showing the clock (Wallpaper & style too) reads the font; never fail on it.
        val font =
            try {
                android.provider.Settings.Secure.getInt(
                    ctx.contentResolver,
                    LOCKSCREEN_CLOCK_FONT_SETTING,
                    0,
                )
            } catch (e: SecurityException) {
                0
            }
        val family =
            when (font) {
                1 -> "sans-serif"
                2 -> "serif"
                3 -> "sans-serif-condensed"
                4 -> "monospace"
                5 -> "roboto-flex"
                6 -> "casual"
                7 -> "cursive"
                8 -> "sans-serif-thin"
                9 -> "sans-serif-black"
                10 -> "sans-serif-condensed-light"
                11 -> "sans-serif-smallcaps"
                12 -> "serif-monospace"
                else -> return FLEX_TYPEFACE
            }
        return Typeface.create(family, Typeface.NORMAL)
    }

    companion object {
        // 750ms @ 120hz -> 90 frames of animation
        // In practice, 30 looks good enough and limits our memory usage
        const val NUM_CLOCK_FONT_ANIMATION_STEPS = 30

        val FLEX_TYPEFACE: Typeface by lazy {
            // TODO(b/364680873): Move constant to config_clockFontFamily when shipping
            Typeface.create("google-sans-flex-clock", Typeface.NORMAL)
        }
    }
}
