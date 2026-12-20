/*
 * Copyright (C) 2026 GraphiumOS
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
package com.android.systemui.shared.clocks.graphium

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.icu.util.TimeZone
import android.text.format.DateFormat
import android.view.View
import com.android.systemui.customization.R
import com.android.systemui.customization.clocks.view.DefaultClockFaceLayout
import com.android.systemui.plugins.keyguard.VRect
import com.android.systemui.plugins.keyguard.data.model.AlarmData
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.data.model.ZenData
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAnimations
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEventListeners
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPickerConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPositionAnimationArgs
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.plugins.keyguard.ui.clocks.ThemeConfig
import com.android.systemui.plugins.keyguard.ui.clocks.TimeFormatKind
import java.io.PrintWriter
import java.util.Calendar
import java.util.Locale

private fun nameRes(style: GraphiumClockStyle) =
    when (style) {
        GraphiumClockStyle.DIGITAL -> R.string.graphium_clock_digital
        GraphiumClockStyle.STACKED -> R.string.graphium_clock_stacked
        GraphiumClockStyle.OVERLAP -> R.string.graphium_clock_overlap
        GraphiumClockStyle.OUTLINE -> R.string.graphium_clock_outline
        GraphiumClockStyle.WORDS -> R.string.graphium_clock_words
        GraphiumClockStyle.ANALOG -> R.string.graphium_clock_analog
        GraphiumClockStyle.DATE -> R.string.graphium_clock_date
        GraphiumClockStyle.DOTS -> R.string.graphium_clock_dots
        GraphiumClockStyle.SEGMENTS -> R.string.graphium_clock_segments
        GraphiumClockStyle.RINGS -> R.string.graphium_clock_rings
    }

/** What Wallpaper & style shows for a design. The thumbnail is the clock itself at 10:08. */
fun graphiumClockPickerConfig(
    context: Context,
    resources: Resources,
    style: GraphiumClockStyle,
): ClockPickerConfig {
    val name = resources.getString(nameRes(style))
    return ClockPickerConfig(
        style.clockId,
        name,
        name,
        thumbnail(context, resources, style),
        isReactiveToTone = true,
    )
}

private fun thumbnail(
    context: Context,
    resources: Resources,
    style: GraphiumClockStyle,
): Drawable {
    val size = (96 * resources.displayMetrics.density).toInt()
    val view = GraphiumClockView(context, style, isLargeClock = true, Typeface.DEFAULT_BOLD)
    val spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
    view.measure(spec, spec)
    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.translate((size - view.measuredWidth) / 2f, (size - view.measuredHeight) / 2f)
    view.draw(canvas)
    return BitmapDrawable(resources, bitmap)
}

class GraphiumClockController(
    private val context: Context,
    private val resources: Resources,
    private val style: GraphiumClockStyle,
    private val seedColor: Int?,
    private val typeface: Typeface,
) : ClockController {
    private var timeZoneId = TimeZone.getDefault().id
    private var formatKind =
        if (DateFormat.is24HourFormat(context)) TimeFormatKind.FULL_DAY
        else TimeFormatKind.HALF_DAY

    private val small = Face(isLargeClock = false)
    private val large = Face(isLargeClock = true)

    override val smallClock: ClockFaceController = small
    override val largeClock: ClockFaceController = large

    override val config =
        ClockConfig(
            style.clockId,
            resources.getString(nameRes(style)),
            resources.getString(nameRes(style)),
        )

    override val eventListeners = ClockEventListeners()

    override val events =
        object : ClockEvents {
            override fun onTimeZoneChanged(timeZone: TimeZone) {
                timeZoneId = timeZone.id
                tick()
            }

            override fun onTimeFormatChanged(formatKind: TimeFormatKind) {
                this@GraphiumClockController.formatKind = formatKind
                tick()
            }

            override fun onLocaleChanged(locale: Locale) = tick()

            override fun onWeatherDataChanged(data: WeatherData) {}

            override fun onAlarmDataChanged(data: AlarmData) {}

            override fun onZenDataChanged(data: ZenData) {}
        }

    override fun initialize(isDarkTheme: Boolean, dozeFraction: Float, foldFraction: Float) {
        listOf(small, large).forEach {
            it.events.onThemeChanged(it.theme.copy(isDarkTheme = isDarkTheme))
            it.animations.doze(dozeFraction)
            it.events.onTimeTick()
        }
    }

    override fun dump(pw: PrintWriter) {}

    private fun tick() {
        small.events.onTimeTick()
        large.events.onTimeTick()
    }

    private inner class Face(isLargeClock: Boolean) : ClockFaceController {
        override val view =
            GraphiumClockView(context, style, isLargeClock, typeface).apply {
                // The lock screen relies on these ids for the top level clock views.
                id =
                    if (isLargeClock) ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE
                    else ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL
            }

        override val layout = DefaultClockFaceLayout(view)

        override val config = ClockFaceConfig()

        override var theme = ThemeConfig(true, seedColor)

        override val events =
            object : ClockFaceEvents {
                override fun onTimeTick() {
                    view.setTime(
                        Calendar.getInstance(java.util.TimeZone.getTimeZone(timeZoneId)),
                        formatKind == TimeFormatKind.FULL_DAY,
                    )
                }

                override fun onThemeChanged(theme: ThemeConfig) {
                    this@Face.theme = theme
                    view.setColors(theme.getDefaultColor(context), theme.getAodColor(context))
                }

                override fun onFontSettingChanged(fontSizePx: Float) {
                    if (!isLargeClock) view.setSmallTextSize(fontSizePx)
                }

                override fun onTargetRegionChanged(targetRegion: VRect) {}

                override fun onSecondaryDisplayChanged(onSecondaryDisplay: Boolean) {}
            }

        override val animations =
            object : ClockAnimations {
                override fun enter() {}

                override fun doze(fraction: Float) = view.setDoze(fraction)

                override fun fold(fraction: Float) {}

                override fun charge() {}

                override fun onPickerCarouselSwiping(swipingFraction: Float) {}

                override fun onPositionAnimated(args: ClockPositionAnimationArgs) {}

                override fun onFidgetTap(x: Float, y: Float) {}

                override fun onFontAxesChanged(style: ClockAxisStyle) {}
            }

        init {
            view.setColors(theme.getDefaultColor(context), theme.getAodColor(context))
            events.onTimeTick()
        }
    }
}
