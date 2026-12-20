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

package com.android.systemui.cocoon.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.min

/** Where a drop is, as fractions of the pill: its center and width, and its height. */
internal class Drop(val center: Float, val width: Float, val height: Float)

/**
 * The two drops of a swipe. [progress] is how far it has gone, from -1 (to the next item, the
 * finger moving left) to 1. The pill shrinks towards the curve on the side it leaves by, while a
 * second drop buds out of the other side, breaks off and stretches into the new pill.
 */
internal fun drops(progress: Float): Pair<Drop, Drop?> {
    if (progress == 0f) return Drop(0.5f, 1f, 1f) to null
    val a = abs(progress).coerceAtMost(1f)
    val old: Drop
    val new: Drop
    if (a < 0.5f) {
        val t = a * 2f
        old = Drop(lerp(0.5f, 0.3f, t), lerp(1f, 0.55f, t), 1f)
        new = Drop(lerp(0.8f, 0.78f, t), lerp(0.18f, 0.35f, t), lerp(0.6f, 0.9f, t))
    } else {
        val t = (a - 0.5f) * 2f
        val shrink = min(1f, t * 1.6f)
        old = Drop(lerp(0.3f, 0f, shrink), lerp(0.55f, 0.06f, shrink), lerp(1f, 0.5f, shrink))
        new = Drop(lerp(0.78f, 0.5f, t), lerp(0.35f, 1f, t * t), lerp(0.9f, 1f, t))
    }
    // The other direction is the mirror image.
    return if (progress < 0f) old to new
    else
        Drop(1f - old.center, old.width, old.height) to
            Drop(1f - new.center, new.width, new.height)
}

private fun DrawScope.drop(drop: Drop, inset: Float, color: Color) {
    val pillWidth = size.width - inset * 2
    val pillHeight = size.height - inset * 2
    val height = pillHeight * drop.height
    val width = (pillWidth * drop.width).coerceAtLeast(height * 0.4f)
    drawRoundRect(
        color = color,
        topLeft = Offset(inset + pillWidth * drop.center - width / 2f, inset + (pillHeight - height) / 2f),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2f),
    )
}

/**
 * The background of the pill. With [liquid], drops that come close are joined by a neck: the
 * shapes are blurred and the blur is cut off sharply again. [inset] is the room around the pill
 * that the blur needs.
 */
@Composable
internal fun LiquidPill(progress: Float, liquid: Boolean, inset: Dp, color: Color, modifier: Modifier) {
    val density = LocalDensity.current
    val gooey =
        remember(density) {
            val blur = with(density) { inset.toPx() } * 0.8f
            val threshold =
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f, 0f,
                        0f, 0f, 1f, 0f, 0f,
                        0f, 0f, 0f, 28f, -28f * 127f,
                    )
                )
            PlatformRenderEffect.createColorFilterEffect(
                    ColorMatrixColorFilter(threshold),
                    PlatformRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL),
                )
                .asComposeRenderEffect()
        }
    Canvas(
        modifier
            // The whole shape is see-through, so the edge is cut before this is applied.
            .graphicsLayer { alpha = 0.92f }
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                renderEffect = if (liquid && progress != 0f) gooey else null
            }
            .fillMaxSize()
    ) {
        val (old, new) = drops(progress)
        val insetPx = inset.toPx()
        drop(old, insetPx, color)
        new?.let { drop(it, insetPx, color) }
    }
}
