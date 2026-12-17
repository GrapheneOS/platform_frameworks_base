/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.shade.ui.composable

import android.ext.settings.ExtSettings
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberLiveSetting
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.shade.ui.ShadeColors
import kotlin.math.PI
import kotlin.math.sin

/** Scrim for QS/Shade, this will fill the max size, so it should be inside a Box like layout. */
@Composable
fun ContentScope.ShadePanelScrim(isTransparencyEnabled: Boolean, modifier: Modifier = Modifier) {
    // This is the background for the whole scene, as the elements don't necessarily provide
    // a background that extends to the edges.
    Spacer(
        modifier =
            modifier
                .element(Shade.Elements.BackgroundScrim)
                .fillMaxSize()
                .background(color = scrimColor(isTransparencyEnabled))
    )
}

@Composable
@ReadOnlyComposable
private fun scrimColor(isTransparencyEnabled: Boolean): Color {
    // Read configuration to invalidate on changes
    LocalConfiguration.current
    return Color(
        ShadeColors.shadePanel(
            context = LocalContext.current,
            blurSupported = isTransparencyEnabled,
            withScrim = true,
        )
    )
}

/**
 * The quick settings background: a see-through pane of glass over the blurred screen. Opening from
 * the home screen or an app, it pours down like water, with a wavy edge that settles once open, and
 * drains back up on closing.
 */
@Composable
fun ContentScope.QsWaterGlassScrim(isTransparencyEnabled: Boolean, modifier: Modifier = Modifier) {
    // Darken what is behind, for the content to stand out. Without blur, hide it
    val transparency =
        rememberLiveSetting(Settings.Secure.QS_GLASS_TRANSPARENCY) {
            ExtSettings.QS_GLASS_TRANSPARENCY.get(it)
        }
    val glass =
        if (isTransparencyEnabled) {
            Color.Black.copy(alpha = 1f - transparency.coerceIn(0, 100) / 100f)
        } else {
            GlassSolid
        }
    val sheen = if (isTransparencyEnabled) Color.White else Color.Transparent
    Spacer(
        modifier =
            modifier.element(Shade.Elements.BackgroundScrim).fillMaxSize().drawWithCache {
                val surface = Path()
                val crest = Path()
                val glassSheen =
                    Brush.verticalGradient(
                        0f to sheen.copy(alpha = sheen.alpha * SheenAlpha),
                        .35f to Color.Transparent,
                    )
                val amplitude = WaveAmplitude.toPx()

                // A path covering the pane down to a sine wave around [level]
                fun Path.wave(level: Float, height: Float, phase: Float) {
                    reset()
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    for (i in WaveSteps downTo 0) {
                        val turn = WaveCount * i / WaveSteps
                        val y = level + height * sin(phase + 2f * PI.toFloat() * turn)
                        lineTo(size.width * i / WaveSteps, y)
                    }
                    close()
                }

                onDrawBehind {
                    // Read while drawing, so dragging doesn't recompose
                    val open = openFractionFromGone(layoutState.currentTransition)
                    if (open >= 1f) {
                        drawRect(glass)
                        drawRect(glassSheen)
                        return@onDrawBehind
                    }
                    if (open <= 0f) return@onDrawBehind

                    // Calm at both ends, roughest half way
                    val height = amplitude * sin(PI.toFloat() * open)
                    val level = (size.height + amplitude) * open
                    val phase = 4f * PI.toFloat() * open
                    // A second, fainter wave behind the first gives the water some depth
                    crest.wave(level + height, height, phase + PI.toFloat() / 2f)
                    drawPath(crest, glass.copy(alpha = glass.alpha * .5f))
                    surface.wave(level, height, phase)
                    drawPath(surface, glass)
                    drawPath(surface, glassSheen)
                    drawPath(
                        surface,
                        sheen.copy(alpha = sheen.alpha * CrestAlpha * sin(PI.toFloat() * open)),
                        style = Stroke(width = CrestWidth.toPx()),
                    )
                }
            }
    )
}

/** How far open quick settings is while it moves from or to Gone, and 1 the rest of the time. */
private fun openFractionFromGone(transition: TransitionState.Transition?): Float {
    if (transition?.isTransitioningBetween(Scenes.Gone, Scenes.QuickSettings) != true) return 1f
    val progress = transition.progress
    return if (transition.isTransitioning(to = Scenes.QuickSettings)) progress else 1f - progress
}

private val GlassSolid = Color(0xFF1C1C1E)
private const val SheenAlpha = .14f
private const val CrestAlpha = .55f
private const val WaveCount = 1.5f
private const val WaveSteps = 48
private val WaveAmplitude = 26.dp
private val CrestWidth = 1.5.dp
