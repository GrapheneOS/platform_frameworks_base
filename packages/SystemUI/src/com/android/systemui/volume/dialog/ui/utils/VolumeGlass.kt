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

package com.android.systemui.volume.dialog.ui.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import com.android.internal.R as internalR
import com.android.internal.graphics.ColorUtils
import com.android.systemui.res.R

/** What is on is filled as in quick settings: white in the light theme, else with the accent. */
fun volumeFillColor(context: Context): Int =
    if (context.resources.configuration.isNightModeActive) {
        context.getColor(internalR.color.materialColorPrimary)
    } else {
        Color.WHITE
    }

/** The tint of content on [volumeFillColor]. */
fun volumeOnFillColor(context: Context): Int =
    if (context.resources.configuration.isNightModeActive) {
        context.getColor(internalR.color.materialColorOnPrimary)
    } else {
        context.getColor(internalR.color.materialColorPrimary)
    }

/**
 * A pane of the glass of the home screen dock, in its colors for the light or dark theme. It stays a
 * [GradientDrawable], for the volume dialog to change its corners as usual. No border is drawn along
 * a square top, which is where the pane continues into another one.
 */
class GlassPaneDrawable(private val context: Context) : GradientDrawable() {

    private val strokeSize = 1.25f * context.resources.displayMetrics.density
    private val strokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeSize
            color = context.getColor(R.color.volume_glass_stroke)
        }
    private val strokePath = Path()
    private val strokeBounds = RectF()

    init {
        orientation = Orientation.BR_TL
        setBlurred(false)
    }

    /** Without blur behind it, the pane is opaque, for its content to stand out. */
    fun setBlurred(isBlurred: Boolean) {
        val fill =
            intArrayOf(
                context.getColor(R.color.volume_glass_fill_start),
                context.getColor(R.color.volume_glass_fill_end),
            )
        if (!isBlurred) {
            val solid = context.getColor(R.color.volume_glass_solid)
            for (i in fill.indices) {
                fill[i] = ColorUtils.compositeColors(fill[i], solid)
            }
        }
        colors = fill
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        strokeBounds.set(bounds)
        strokeBounds.inset(strokeSize / 2, strokeSize / 2)
        val radii = cornerRadii
        val isTopSquare = radii != null && radii[0] == 0f && radii[2] == 0f
        strokePath.reset()
        if (radii != null) {
            strokePath.addRoundRect(strokeBounds, radii, Path.Direction.CW)
        } else {
            strokePath.addRoundRect(strokeBounds, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        val save = canvas.save()
        if (isTopSquare) {
            canvas.clipRect(
                bounds.left.toFloat(),
                bounds.top + strokeSize,
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
            )
        }
        canvas.drawPath(strokePath, strokePaint)
        canvas.restoreToCount(save)
    }
}
