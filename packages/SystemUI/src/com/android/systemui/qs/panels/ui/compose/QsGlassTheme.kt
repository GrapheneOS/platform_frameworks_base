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

package com.android.systemui.qs.panels.ui.compose

import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.android.compose.theme.LocalAndroidColorScheme

/** The light caught by the edges of a pane of glass, or null where there is no glass. */
private val LocalGlassRim = staticCompositionLocalOf<Brush?> { null }

private val GlassRimWidth = 1.dp

/** The warm colors of the sun, for brightness and the comfort filters, whatever the theme. */
internal val SunnyColor = Color(0xFFE59500)
internal val OnSunnyColor = Color(0xFF4E2F00)

/** Draws the rim of the glass theme around [shape], over the content. Nothing outside of it. */
@Composable
fun Modifier.glassRim(shape: Shape): Modifier {
    val look = LocalQsLook.current
    if (look?.border == true) {
        val color = look.borderColor ?: MaterialTheme.colorScheme.onSurface.copy(alpha = .35f)
        return border(look.borderWidth.dp, color, shape)
    }
    val rim = LocalGlassRim.current ?: return this
    return border(GlassRimWidth, rim, shape)
}

/**
 * A control center look for quick settings: frosted panes with a bright rim over the darkened
 * screen, with white content, in either system theme. What is on is filled with white when the theme
 * is light, and with the theme's accent color when it is dark.
 */
@Composable
fun QsGlassTheme(content: @Composable () -> Unit) {
    // Read from the device theme, before overriding it below
    val isDark = isSystemInDarkTheme()
    val systemScheme = MaterialTheme.colorScheme
    val colors =
        remember(systemScheme, isDark) {
            val fill = if (isDark) systemScheme.primary else Color.White
            val accent = if (isDark) systemScheme.onPrimary else systemScheme.primary
            darkColorScheme(
                primary = fill,
                onPrimary = iconTone(fill, accent),
                primaryContainer = systemScheme.primaryContainer,
                onPrimaryContainer = systemScheme.onPrimaryContainer,
                tertiary = systemScheme.tertiary,
                tertiaryContainer = systemScheme.tertiaryContainer,
                onTertiaryContainer = systemScheme.onTertiaryContainer,
                surface = Color(0xFF2C2C2E),
                onSurface = Color.White,
                onSurfaceVariant = Color.White.copy(alpha = .7f),
            )
        }
    // Parts such as the header and the battery pick their colors by the system theme
    val configuration = LocalConfiguration.current
    // These are remembered, as providing a new instance recomposes the whole panel
    val darkConfiguration =
        remember(configuration) {
            Configuration(configuration).apply {
                uiMode =
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        Configuration.UI_MODE_NIGHT_YES
            }
        }
    val systemColors = LocalAndroidColorScheme.current
    val androidColors =
        remember(systemColors) {
            systemColors.withSurfaceEffects(
                first = Color.White.copy(alpha = .16f),
                second = Color.White.copy(alpha = .26f),
            )
        }
    // Lit from the top start, with a fainter glint on the far side
    val rim = remember {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = .55f),
            .5f to Color.White.copy(alpha = .08f),
            1f to Color.White.copy(alpha = .3f),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }
    MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography) {
        CompositionLocalProvider(
            LocalConfiguration provides darkConfiguration,
            LocalAndroidColorScheme provides androidColors,
            LocalGlassRim provides rim,
            content = content,
        )
    }
}

/**
 * The tone of [accent] to draw an icon with on [fill]: the accent itself if it stands out enough,
 * else shaded towards black or white, whichever contrasts more, until it does.
 */
private fun iconTone(fill: Color, accent: Color): Color {
    // Above this luminance, black contrasts more than white
    val end = if (fill.luminance() > .179f) Color.Black else Color.White
    for (step in 0..ToneSteps) {
        val tone = lerp(accent, end, step / ToneSteps.toFloat())
        val lighter = maxOf(tone.luminance(), fill.luminance())
        val darker = minOf(tone.luminance(), fill.luminance())
        if ((lighter + .05f) / (darker + .05f) >= MinIconContrast) return tone
    }
    return end
}

private const val ToneSteps = 20
private const val MinIconContrast = 4.5f
