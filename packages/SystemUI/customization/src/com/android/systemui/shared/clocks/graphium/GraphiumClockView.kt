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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The lock screen clock designs added by GraphiumOS. */
enum class GraphiumClockStyle(val clockId: String) {
    DIGITAL("GRAPHIUM_DIGITAL"),
    STACKED("GRAPHIUM_STACKED"),
    OVERLAP("GRAPHIUM_OVERLAP"),
    OUTLINE("GRAPHIUM_OUTLINE"),
    WORDS("GRAPHIUM_WORDS"),
    ANALOG("GRAPHIUM_ANALOG");

    companion object {
        fun fromId(clockId: String?) = values().firstOrNull { it.clockId == clockId }
    }
}

/**
 * Draws one clock face. Text designs are laid out at [UNIT] text size and then scaled to fit, so
 * every font fills the same space. The small face is a single line for all designs but analog.
 */
class GraphiumClockView(
    context: Context,
    private val style: GraphiumClockStyle,
    private val isLargeClock: Boolean,
    typeface: Typeface,
) : View(context) {
    private class Line(val text: String, val x: Float, val baseline: Float, val role: Role)

    private enum class Role {
        PRIMARY,
        SECONDARY,
        OUTLINE,
    }

    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textAlign = Paint.Align.CENTER
            textSize = UNIT
            fontFeatureSettings = "tnum"
        }

    private var hour24 = 10
    private var minute = 8
    private var is24Hour = false
    private var lines: List<Line> = emptyList()
    private var contentWidth = 1f
    private var contentHeight = 1f

    private var color = Color.WHITE
    private var aodColor = Color.WHITE
    private var doze = 0f

    /** Target text size of the small face, in pixels. */
    private var smallTextSizePx = 40f * resources.displayMetrics.density

    private val isAnalog = style == GraphiumClockStyle.ANALOG

    init {
        layoutText()
    }

    fun setTime(calendar: Calendar, is24Hour: Boolean) {
        hour24 = calendar.get(Calendar.HOUR_OF_DAY)
        minute = calendar.get(Calendar.MINUTE)
        this.is24Hour = is24Hour
        contentDescription = "${hourText()}:${minuteText()}"
        val oldWidth = contentWidth
        val oldHeight = contentHeight
        layoutText()
        if (oldWidth != contentWidth || oldHeight != contentHeight) requestLayout()
        invalidate()
    }

    fun setColors(color: Int, aodColor: Int) {
        this.color = color
        this.aodColor = aodColor
        invalidate()
    }

    fun setDoze(fraction: Float) {
        doze = fraction.coerceIn(0f, 1f)
        invalidate()
    }

    fun setSmallTextSize(px: Float) {
        smallTextSizePx = px
        requestLayout()
    }

    private fun displayHour(): Int = if (is24Hour) hour24 else ((hour24 + 11) % 12) + 1

    private fun hourText(): String = displayHour().toString().padStart(2, '0')

    private fun minuteText(): String = minute.toString().padStart(2, '0')

    private fun layoutText() {
        if (isAnalog) {
            contentWidth = UNIT
            contentHeight = UNIT
            return
        }
        val bounds = Rect()
        paint.textSize = UNIT
        paint.getTextBounds("0", 0, 1, bounds)
        val cap = bounds.height().toFloat()
        val gap = UNIT * 0.08f
        val result = mutableListOf<Line>()
        val singleLine = !isLargeClock || style == GraphiumClockStyle.DIGITAL
        when {
            singleLine -> {
                val text = "${if (is24Hour) hourText() else displayHour()}:${minuteText()}"
                result.add(Line(text, 0f, cap, Role.PRIMARY))
                contentHeight = cap
            }
            style == GraphiumClockStyle.WORDS -> {
                val words = words()
                val step = cap * 1.55f
                words.forEachIndexed { index, word ->
                    val role = if (index == 0) Role.PRIMARY else Role.SECONDARY
                    result.add(Line(word, 0f, cap * 1.2f + step * index, role))
                }
                // Room below the last line for descenders.
                contentHeight = cap * 1.6f + step * (words.size - 1)
            }
            else -> {
                val step = if (style == GraphiumClockStyle.OVERLAP) cap * 0.62f else cap + gap
                val shift = if (style == GraphiumClockStyle.OVERLAP) UNIT * 0.14f else 0f
                val hourRole =
                    if (style == GraphiumClockStyle.OUTLINE) Role.OUTLINE else Role.PRIMARY
                val minuteRole =
                    if (style == GraphiumClockStyle.OUTLINE) Role.PRIMARY else Role.SECONDARY
                result.add(Line(hourText(), -shift, cap, hourRole))
                result.add(Line(minuteText(), shift, cap + step, minuteRole))
                contentHeight = cap + step
            }
        }
        lines = result
        var halfWidth = 0f
        result.forEach {
            val half = paint.measureText(it.text) / 2f + kotlin.math.abs(it.x)
            if (half > halfWidth) halfWidth = half
        }
        // A little side room for outline strokes and slanted glyphs.
        contentWidth = halfWidth * 2f + gap
        contentHeight += gap
    }

    private fun words(): List<String> {
        val hour = NUMBERS[((hour24 + 11) % 12) + 1]
        val rest =
            when {
                minute == 0 -> listOf("o'clock")
                minute < 10 -> listOf("oh", NUMBERS[minute])
                minute < 20 -> listOf(NUMBERS[minute])
                minute % 10 == 0 -> listOf(TENS[minute / 10])
                else -> listOf(TENS[minute / 10], NUMBERS[minute % 10])
            }
        return listOf(hour) + rest
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val metrics = resources.displayMetrics
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val maxWidth =
            if (widthMode == MeasureSpec.UNSPECIFIED) metrics.widthPixels
            else MeasureSpec.getSize(widthMeasureSpec)
        val maxHeight =
            if (heightMode == MeasureSpec.UNSPECIFIED) metrics.heightPixels
            else MeasureSpec.getSize(heightMeasureSpec)

        val targetWidth: Float
        val targetHeight: Float
        if (isLargeClock) {
            val widthFraction =
                when (style) {
                    GraphiumClockStyle.DIGITAL -> 0.86f
                    GraphiumClockStyle.ANALOG -> 0.72f
                    GraphiumClockStyle.WORDS -> 0.76f
                    else -> 0.62f
                }
            val scale =
                min(
                    min(metrics.widthPixels * widthFraction, maxWidth.toFloat()) / contentWidth,
                    min(metrics.heightPixels * 0.46f, maxHeight.toFloat()) / contentHeight,
                )
            targetWidth = contentWidth * scale
            targetHeight = contentHeight * scale
        } else {
            val preferred = if (isAnalog) smallTextSizePx * 1.4f else smallTextSizePx * 0.85f
            val height =
                if (heightMode == MeasureSpec.EXACTLY) maxHeight.toFloat()
                else min(preferred, maxHeight.toFloat())
            val scale =
                min(min(preferred, height) / contentHeight, maxWidth.toFloat() / contentWidth)
            targetWidth = contentWidth * scale
            targetHeight = height
        }
        setMeasuredDimension(
            resolveSize(targetWidth.roundToInt(), widthMeasureSpec),
            resolveSize(targetHeight.roundToInt(), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val scale = min(width / contentWidth, height / contentHeight)
        canvas.save()
        canvas.translate(width / 2f, (height - contentHeight * scale) / 2f)
        canvas.scale(scale, scale)
        if (isAnalog) drawAnalog(canvas) else drawText(canvas)
        canvas.restore()
    }

    private fun drawText(canvas: Canvas) {
        val base = blend(color, aodColor, doze)
        lines.forEach { line ->
            paint.textSize = UNIT
            paint.style = Paint.Style.FILL
            paint.color = base
            when (line.role) {
                Role.PRIMARY -> {}
                Role.SECONDARY -> paint.alpha = (Color.alpha(base) * 0.66f).roundToInt()
                Role.OUTLINE -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = UNIT * (0.035f - 0.015f * doze)
                }
            }
            canvas.drawText(line.text, line.x, line.baseline, paint)
        }
    }

    private fun drawAnalog(canvas: Canvas) {
        val base = blend(color, aodColor, doze)
        val radius = UNIT / 2f
        val cy = radius
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = base
        paint.alpha = 130
        for (i in 0 until 12) {
            val major = i % 3 == 0
            paint.strokeWidth = UNIT * if (major) 0.025f else 0.012f
            val angle = Math.toRadians(i * 30.0)
            val inner = radius * if (major) 0.82f else 0.88f
            canvas.drawLine(
                inner * sin(angle).toFloat(),
                cy - inner * cos(angle).toFloat(),
                radius * 0.95f * sin(angle).toFloat(),
                cy - radius * 0.95f * cos(angle).toFloat(),
                paint,
            )
        }
        paint.color = base
        drawHand(canvas, cy, ((hour24 % 12) + minute / 60.0) * 30.0, radius * 0.5f, 0.06f)
        paint.alpha = 180
        drawHand(canvas, cy, minute * 6.0, radius * 0.74f, 0.035f)
        paint.style = Paint.Style.FILL
        paint.color = base
        canvas.drawCircle(0f, cy, UNIT * 0.04f, paint)
    }

    private fun drawHand(canvas: Canvas, cy: Float, degrees: Double, length: Float, width: Float) {
        val angle = Math.toRadians(degrees)
        paint.strokeWidth = UNIT * width
        canvas.drawLine(
            0f,
            cy,
            length * sin(angle).toFloat(),
            cy - length * cos(angle).toFloat(),
            paint,
        )
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int =
        Color.argb(
            lerp(Color.alpha(from), Color.alpha(to), fraction),
            lerp(Color.red(from), Color.red(to), fraction),
            lerp(Color.green(from), Color.green(to), fraction),
            lerp(Color.blue(from), Color.blue(to), fraction),
        )

    private fun lerp(from: Int, to: Int, fraction: Float) =
        (from + (to - from) * fraction).roundToInt()

    private companion object {
        const val UNIT = 100f
        val NUMBERS =
            arrayOf(
                "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
                "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
                "seventeen", "eighteen", "nineteen",
            )
        val TENS = arrayOf("", "ten", "twenty", "thirty", "forty", "fifty")
    }
}
