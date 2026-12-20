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

import android.database.ContentObserver
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.theme.LocalAndroidColorScheme
import org.json.JSONObject

/**
 * The user's look of quick settings (Settings > Graphium > Quick settings > Customize
 * appearance), saved as JSON in Settings.Secure.QS_LOOK. A null color or size follows the theme,
 * and without a theme stays as the panel has it.
 */
data class QsLook(
    val theme: String,
    val background: Color?,
    val tile: Color?,
    val selected: Color?,
    val selectedContent: Color?,
    val text: Color?,
    val secondaryText: Color?,
    val media: Color?,
    val button: Color?,
    val buttonIcon: Color?,
    val borderColor: Color?,
    val headerText: Color?,
    val backgroundOpacity: Int,
    val contentOpacity: Int,
    val tileOpacity: Int,
    val selectedOpacity: Int,
    val radius: Int?,
    val buttonRadius: Int?,
    val border: Boolean,
    val borderWidth: Int,
    val textScale: Int,
    val font: String,
    val textShadow: Boolean,
    val shadow: Int,
    val keepReadable: Boolean,
) {
    companion object {
        /** Null if nothing is customized. */
        fun parse(json: String?): QsLook? {
            if (json.isNullOrEmpty()) return null
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
            if (o.length() == 0) return null
            fun color(key: String): Color? = if (o.has(key)) Color(o.optInt(key)) else null
            fun number(key: String): Int? = if (o.has(key)) o.optInt(key) else null
            return QsLook(
                theme = o.optString("theme"),
                background = color("background"),
                tile = color("tile"),
                selected = color("selected"),
                selectedContent = color("selectedContent"),
                text = color("text"),
                secondaryText = color("secondaryText"),
                media = color("media"),
                button = color("button"),
                buttonIcon = color("buttonIcon"),
                borderColor = color("borderColor"),
                headerText = color("headerText"),
                backgroundOpacity = o.optInt("backgroundOpacity", 100).coerceIn(0, 100),
                contentOpacity = o.optInt("contentOpacity", 100).coerceIn(20, 100),
                tileOpacity = o.optInt("tileOpacity", 100).coerceIn(0, 100),
                selectedOpacity = o.optInt("selectedOpacity", 100).coerceIn(20, 100),
                radius = number("radius")?.coerceIn(0, 48),
                buttonRadius = number("buttonRadius")?.coerceIn(0, 24),
                border = o.optBoolean("border"),
                borderWidth = o.optInt("borderWidth", 1).coerceIn(1, 4),
                textScale = o.optInt("textScale", 100).coerceIn(70, 130),
                font = o.optString("font"),
                textShadow = o.optBoolean("textShadow"),
                shadow = o.optInt("shadow").coerceIn(0, 16),
                keepReadable = o.optBoolean("keepReadable", true),
            )
        }
    }
}

/** The colors a theme stands for. */
private data class Palette(
    val background: Color,
    val tile: Color,
    val selected: Color,
    val selectedContent: Color,
    val text: Color,
    val secondaryText: Color,
)

val LocalQsLook = staticCompositionLocalOf<QsLook?> { null }

/** The color of the header's clock, date and status where the look sets one, else null. */
val LocalQsHeaderColor = staticCompositionLocalOf<Color?> { null }

@Composable
private fun palette(theme: String): Palette? {
    val red = Color(0xFFE5372D)
    val grey = Color(0xFF8E8E93)
    val dark = Color(0xFF1C1C1E)
    val graphite = Palette(dark, Color(0xFF2C2C2E), red, Color.White, Color.White, grey)
    return when (theme) {
        "GRAPHITE" -> graphite
        "LIGHT" -> Palette(Color.White, Color(0xFFECECEF), red, Color.White, dark, grey)
        "AMOLED" -> graphite.copy(background = Color.Black, tile = dark)
        "FROSTED" ->
            Palette(
                Color(0x66000000), Color(0x33FFFFFF), Color.White, dark,
                Color.White, Color(0xB3FFFFFF),
            )
        "MIDNIGHT" ->
            Palette(
                Color(0xFF0F1B33), Color(0xFF1B2B4D), Color(0xFF64B5F6), Color(0xFF0F1B33),
                Color(0xFFEAF2FF), Color(0xFF7B8BA6),
            )
        "MATERIAL_YOU" -> {
            val context = LocalContext.current
            val night = isSystemInDarkTheme()
            fun c(darkRes: Int, lightRes: Int) =
                Color(context.getColor(if (night) darkRes else lightRes))
            Palette(
                c(android.R.color.system_neutral1_900, android.R.color.system_neutral1_50),
                c(android.R.color.system_neutral1_800, android.R.color.system_accent2_100),
                c(android.R.color.system_accent1_200, android.R.color.system_accent1_600),
                c(android.R.color.system_accent1_900, android.R.color.system_accent1_0),
                c(android.R.color.system_neutral1_50, android.R.color.system_neutral1_900),
                c(android.R.color.system_neutral2_400, android.R.color.system_neutral2_500),
            )
        }
        else -> null
    }
}

private fun Color.opacity(percent: Int) = copy(alpha = alpha * percent / 100f)

/** Black or white, whichever reads better on [fill]. */
private fun contentOn(fill: Color) = if (fill.luminance() > .179f) Color.Black else Color.White

/**
 * [content] if it can be told apart from [fill] drawn over [behind], else black or white. A ratio of
 * 3 is what large text and icons need.
 */
private fun readable(content: Color, fill: Color, behind: Color): Color {
    val surface = fill.compositeOver(behind.compositeOver(Color.Black))
    val drawn = content.compositeOver(surface)
    val lighter = maxOf(drawn.luminance(), surface.luminance())
    val darker = minOf(drawn.luminance(), surface.luminance())
    return if ((lighter + .05f) / (darker + .05f) >= 3f) content
    else contentOn(surface).copy(alpha = content.alpha)
}

@Composable
private fun rememberQsLook(): QsLook? {
    val context = LocalContext.current
    fun read() =
        Settings.Secure.getStringForUser(
            context.contentResolver,
            Settings.Secure.QS_LOOK,
            UserHandle.USER_CURRENT,
        )
    var json by remember { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    json = read()
                }
            }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.QS_LOOK),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return remember(json) { QsLook.parse(json) }
}

/**
 * Recolors and restyles everything inside according to the user's [QsLook]. Tiles, folders,
 * sliders and buttons take their colors from the theme, which is replaced here.
 */
@Composable
fun QsLookTheme(content: @Composable () -> Unit) {
    val look = rememberQsLook()
    val colors = MaterialTheme.colorScheme
    val androidColors = LocalAndroidColorScheme.current
    val density = LocalDensity.current
    val contentColor = LocalContentColor.current
    val typography = MaterialTheme.typography
    val palette = look?.let { palette(it.theme) }

    var newColors = colors
    var newAndroidColors = androidColors
    var newContentColor = contentColor
    var newTypography = typography
    var newDensity = density
    var headerColor: Color? = null
    var appliedLook = look
    if (look != null) {
        var text = (look.text ?: palette?.text ?: colors.onSurface).opacity(look.contentOpacity)
        var secondary =
            (look.secondaryText ?: palette?.secondaryText ?: colors.onSurfaceVariant)
                .opacity(look.contentOpacity)
        val selected = look.selected ?: palette?.selected ?: colors.primary
        // A chosen fill gets content which can be read on it
        var selectedContent =
            look.selectedContent
                ?: look.selected?.let(::contentOn)
                ?: palette?.selectedContent
                ?: colors.onPrimary
        val tile =
            (look.tile ?: palette?.tile ?: androidColors.surfaceEffect1).opacity(look.tileOpacity)
        val behind =
            (look.background ?: palette?.background)?.opacity(look.backgroundOpacity)
                ?: Color.Black
        headerColor = look.headerText ?: look.text ?: palette?.text
        if (look.keepReadable) {
            text = readable(text, tile, behind)
            secondary = readable(secondary, tile, behind)
            selectedContent = readable(selectedContent, selected, behind)
            headerColor = headerColor?.let { readable(it, behind, Color.Black) }
            look.button?.let { fill ->
                appliedLook =
                    look.copy(buttonIcon = readable(look.buttonIcon ?: text, fill, behind))
            }
        }
        val inner = lerp(tile, text, .12f).copy(alpha = tile.alpha)
        newColors =
            colors.copy(
                primary = selected.opacity(look.selectedOpacity),
                onPrimary = selectedContent,
                primaryFixed = selected,
                onPrimaryFixed = selectedContent,
                onSurface = text,
                onSurfaceVariant = secondary,
                onBackground = text,
                surface = tile,
                surfaceContainer = tile,
                surfaceContainerLow = tile,
                surfaceContainerHigh = inner,
                surfaceContainerHighest = inner,
            )
        newAndroidColors = androidColors.withSurfaceEffects(first = tile, second = inner)
        newContentColor = text
        newTypography = restyled(typography, look)
        newDensity = Density(density.density, density.fontScale * look.textScale / 100f)
    }

    // The same structure with and without a look, so that changing it keeps the panel's state
    MaterialTheme(colorScheme = newColors, typography = newTypography) {
        CompositionLocalProvider(
            LocalAndroidColorScheme provides newAndroidColors,
            LocalContentColor provides newContentColor,
            LocalDensity provides newDensity,
            LocalQsLook provides appliedLook,
            LocalQsHeaderColor provides headerColor,
            content = content,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun restyled(t: Typography, look: QsLook): Typography {
    val family =
        remember(look.font) {
            if (look.font.isEmpty()) null
            else FontFamily(Typeface.create(look.font, Typeface.NORMAL))
        }
    if (family == null && !look.textShadow) return t
    val shadow =
        if (look.textShadow) Shadow(Color.Black.copy(alpha = .6f), Offset(1f, 2f), 4f) else null
    fun TextStyle.s() =
        copy(fontFamily = family ?: fontFamily, shadow = shadow ?: this.shadow)
    return Typography(
        displayLarge = t.displayLarge.s(),
        displayMedium = t.displayMedium.s(),
        displaySmall = t.displaySmall.s(),
        headlineLarge = t.headlineLarge.s(),
        headlineMedium = t.headlineMedium.s(),
        headlineSmall = t.headlineSmall.s(),
        titleLarge = t.titleLarge.s(),
        titleMedium = t.titleMedium.s(),
        titleSmall = t.titleSmall.s(),
        bodyLarge = t.bodyLarge.s(),
        bodyMedium = t.bodyMedium.s(),
        bodySmall = t.bodySmall.s(),
        labelLarge = t.labelLarge.s(),
        labelMedium = t.labelMedium.s(),
        labelSmall = t.labelSmall.s(),
        displayLargeEmphasized = t.displayLargeEmphasized.s(),
        displayMediumEmphasized = t.displayMediumEmphasized.s(),
        displaySmallEmphasized = t.displaySmallEmphasized.s(),
        headlineLargeEmphasized = t.headlineLargeEmphasized.s(),
        headlineMediumEmphasized = t.headlineMediumEmphasized.s(),
        headlineSmallEmphasized = t.headlineSmallEmphasized.s(),
        titleLargeEmphasized = t.titleLargeEmphasized.s(),
        titleMediumEmphasized = t.titleMediumEmphasized.s(),
        titleSmallEmphasized = t.titleSmallEmphasized.s(),
        bodyLargeEmphasized = t.bodyLargeEmphasized.s(),
        bodyMediumEmphasized = t.bodyMediumEmphasized.s(),
        bodySmallEmphasized = t.bodySmallEmphasized.s(),
        labelLargeEmphasized = t.labelLargeEmphasized.s(),
        labelMediumEmphasized = t.labelMediumEmphasized.s(),
        labelSmallEmphasized = t.labelSmallEmphasized.s(),
    )
}

/** The corner radius chosen for tiles and panes, else [fallback]. */
@Composable
fun qsRadius(fallback: Dp): Dp = LocalQsLook.current?.radius?.dp ?: fallback

/** The panel behind everything, where a theme or a background color is chosen. */
@Composable
fun Modifier.qsPanelBackground(shape: Shape): Modifier {
    val look = LocalQsLook.current ?: return this
    val color = look.background ?: palette(look.theme)?.background ?: return this
    return background(color.opacity(look.backgroundOpacity), shape)
}

/** The drop shadow of a pane. Must come before the pane is clipped. */
@Composable
fun Modifier.qsShadow(shape: Shape): Modifier {
    val elevation = LocalQsLook.current?.shadow ?: 0
    return if (elevation > 0) shadow(elevation.dp, shape, clip = false) else this
}
