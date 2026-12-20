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

package com.android.systemui.chargeanim

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.view.View
import java.util.Random
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Draws one frame of the charging animation; [progress] goes from 0 to 1. */
class ChargingAnimationView(
    context: Context,
    private val animationStyle: Int,
    colorMode: Int,
    private val opacity: Float,
    private val showPercent: Boolean,
    private val dim: Boolean,
    private val level: Int,
) : View(context) {

    var progress = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val density = context.resources.displayMetrics.density
    private val color =
        when (colorMode) {
            COLOR_ACCENT -> context.getColor(android.R.color.system_accent1_200)
            COLOR_BY_LEVEL ->
                when {
                    level < 20 -> Color.rgb(255, 82, 82)
                    level < 60 -> Color.rgb(255, 190, 70)
                    else -> Color.rgb(120, 230, 150)
                }
            COLOR_WHITE -> Color.WHITE
            COLOR_BLUE -> Color.rgb(90, 170, 255)
            COLOR_PURPLE -> Color.rgb(190, 140, 255)
            else -> Color.rgb(120, 230, 150)
        }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 56f * density
    }
    private val path = Path()
    private val segment = Path()
    private val arcBounds = RectF()

    /** x position, size, speed and phase of each bubble, all from 0 to 1. */
    private val bubbles =
        Random(SEED).let { random -> Array(BUBBLES) { FloatArray(4) { random.nextFloat() } } }

    /** Fades in quickly and out over the last quarter. */
    private val fade: Float
        get() = min(1f, min(progress / 0.1f, (1f - progress) / 0.25f)).coerceAtLeast(0f)

    override fun onDraw(canvas: Canvas) {
        if (dim) {
            canvas.drawColor(Color.argb((140 * fade).toInt(), 0, 0, 0))
        }
        when (animationStyle) {
            STYLE_RINGS -> drawRings(canvas)
            STYLE_BUBBLES -> drawBubbles(canvas)
            STYLE_LIQUID -> drawLiquid(canvas)
            STYLE_GAUGE -> drawGauge(canvas)
            STYLE_EDGE -> drawEdge(canvas)
            else -> drawRipple(canvas)
        }
        if (showPercent) {
            drawPercent(canvas)
        }
    }

    private fun tint(paint: Paint, alpha: Float) {
        paint.color = color
        paint.alpha = (255 * alpha * opacity * fade).toInt().coerceIn(0, 255)
    }

    private fun drawRipple(canvas: Canvas) {
        val reach = hypot(width.toFloat(), height.toFloat())
        val radius = reach * progress
        stroke.strokeWidth = 28f * density
        tint(stroke, 0.25f)
        canvas.drawCircle(width / 2f, height.toFloat(), radius, stroke)
        stroke.strokeWidth = 6f * density
        tint(stroke, 0.9f)
        canvas.drawCircle(width / 2f, height.toFloat(), radius, stroke)
    }

    private fun drawRings(canvas: Canvas) {
        stroke.strokeWidth = 4f * density
        for (i in 0 until 4) {
            val ring = progress * 1.6f - i * 0.2f
            if (ring <= 0f || ring >= 1f) continue
            tint(stroke, 1f - ring)
            canvas.drawCircle(width / 2f, height / 2f, width * 0.75f * ring, stroke)
        }
    }

    private fun drawBubbles(canvas: Canvas) {
        for (bubble in bubbles) {
            val (x, size, speed, phase) = bubble
            val rise = progress * (0.7f + speed) - phase * 0.3f
            if (rise <= 0f) continue
            val sway = sin((progress * 3f + phase) * 2f * PI.toFloat()) * 10f * density
            tint(fill, 0.35f + 0.5f * size)
            canvas.drawCircle(
                x * width + sway,
                height * (1.05f - rise),
                (3f + 9f * size) * density,
                fill,
            )
        }
    }

    private fun drawLiquid(canvas: Canvas) {
        val filled = min(1f, progress / 0.6f)
        val eased = 1f - (1f - filled) * (1f - filled)
        val top = height * (1f - level / 100f * eased)
        for (layer in 0 until 2) {
            path.rewind()
            path.moveTo(0f, height.toFloat())
            for (i in 0..WAVE_STEPS) {
                val t = i / WAVE_STEPS.toFloat()
                val angle = (t * 1.5f + progress * 2f + layer * 0.5f) * 2f * PI.toFloat()
                path.lineTo(t * width, top + sin(angle) * 10f * density)
            }
            path.lineTo(width.toFloat(), height.toFloat())
            path.close()
            tint(fill, 0.3f)
            canvas.drawPath(path, fill)
        }
    }

    private fun drawGauge(canvas: Canvas) {
        val radius = min(width, height) * 0.28f
        arcBounds.set(
            width / 2f - radius,
            height / 2f - radius,
            width / 2f + radius,
            height / 2f + radius,
        )
        stroke.strokeWidth = 12f * density
        tint(stroke, 0.25f)
        canvas.drawArc(arcBounds, 0f, 360f, false, stroke)
        val filled = min(1f, progress / 0.6f)
        tint(stroke, 1f)
        canvas.drawArc(arcBounds, -90f, 3.6f * level * filled, false, stroke)
    }

    private fun drawEdge(canvas: Canvas) {
        val inset = 6f * density
        val travel = min(1f, progress / 0.7f)
        stroke.strokeWidth = 8f * density
        // Two lights start at the bottom center and meet at the top.
        for (side in intArrayOf(-1, 1)) {
            path.rewind()
            path.moveTo(width / 2f, height - inset)
            val x = if (side < 0) inset else width - inset
            path.lineTo(x, height - inset)
            path.lineTo(x, inset)
            path.lineTo(width / 2f, inset)
            val measure = PathMeasure(path, false)
            val end = measure.length * travel
            segment.rewind()
            measure.getSegment(end - measure.length * 0.35f, end, segment, true)
            tint(stroke, 0.9f)
            canvas.drawPath(segment, stroke)
        }
    }

    private fun drawPercent(canvas: Canvas) {
        text.color = Color.WHITE
        text.alpha = (255 * fade).toInt()
        text.setShadowLayer(8f * density, 0f, 0f, Color.BLACK)
        val baseline = height / 2f - (text.ascent() + text.descent()) / 2f
        canvas.drawText("$level%", width / 2f, baseline, text)
    }

    private companion object {
        const val STYLE_RINGS = 1
        const val STYLE_BUBBLES = 2
        const val STYLE_LIQUID = 3
        const val STYLE_GAUGE = 4
        const val STYLE_EDGE = 5
        const val COLOR_ACCENT = 1
        const val COLOR_BY_LEVEL = 2
        const val COLOR_WHITE = 3
        const val COLOR_BLUE = 4
        const val COLOR_PURPLE = 5
        const val BUBBLES = 36
        const val WAVE_STEPS = 48
        const val SEED = 17L
    }
}
