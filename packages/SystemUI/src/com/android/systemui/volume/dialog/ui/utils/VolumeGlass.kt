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
import android.content.res.Configuration
import android.ext.settings.ExtSettings
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import com.android.systemui.res.R

/** Behind the items on a pane of glass, the same as the tiles of glass quick settings. */
val VolumeGlassItemColor = Color.argb(41, 255, 255, 255)

private const val MIN_TINT = .4f
private val SOLID_COLOR = Color.rgb(0x1C, 0x1C, 0x1E)

/** Content on glass is white in either system theme, so the dialog uses the dark one. */
fun volumeGlassContext(context: Context): Context =
    ContextThemeWrapper(context, R.style.Theme_SystemUI_Dialog_Volume).apply {
        applyOverrideConfiguration(
            Configuration().apply { uiMode = Configuration.UI_MODE_NIGHT_YES }
        )
    }

/**
 * The tint of a pane, following the quick settings glass transparency. The volume panel only blurs
 * what is right behind it, so it keeps a minimum tint for its content to stand out.
 */
fun volumeGlassColor(context: Context, isBlurred: Boolean): Int {
    if (!isBlurred) return SOLID_COLOR
    val transparency = ExtSettings.QS_GLASS_TRANSPARENCY.get(context).coerceIn(0, 100)
    val alpha = maxOf(1f - transparency / 100f, MIN_TINT)
    return Color.argb((alpha * 255).toInt(), 0, 0, 0)
}

/**
 * A pane of glass with the bright rim of glass quick settings. It stays a [GradientDrawable], for the
 * volume dialog to change its color and corners as usual. No rim is drawn along a square top, which
 * is where the pane continues into another one.
 */
class GlassPaneDrawable(context: Context) : GradientDrawable() {

    private val rimWidth = context.resources.displayMetrics.density
    private val rimPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = rimWidth
        }
    private val rimPath = Path()
    private val rimBounds = RectF()

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        rimBounds.set(bounds)
        rimBounds.inset(rimWidth / 2, rimWidth / 2)
        val radii = cornerRadii
        val isTopSquare = radii != null && radii[0] == 0f && radii[2] == 0f
        rimPath.reset()
        if (radii != null) {
            rimPath.addRoundRect(rimBounds, radii, Path.Direction.CW)
        } else {
            rimPath.addRoundRect(rimBounds, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        // Lit from the top left, with a fainter glint on the far side
        rimPaint.shader =
            LinearGradient(
                rimBounds.left,
                rimBounds.top,
                rimBounds.right,
                rimBounds.bottom,
                intArrayOf(
                    Color.argb(140, 255, 255, 255),
                    Color.argb(20, 255, 255, 255),
                    Color.argb(77, 255, 255, 255),
                ),
                floatArrayOf(0f, .5f, 1f),
                Shader.TileMode.CLAMP,
            )
        val save = canvas.save()
        if (isTopSquare) {
            canvas.clipRect(
                bounds.left.toFloat(),
                bounds.top + rimWidth,
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
            )
        }
        canvas.drawPath(rimPath, rimPaint)
        canvas.restoreToCount(save)
    }
}
