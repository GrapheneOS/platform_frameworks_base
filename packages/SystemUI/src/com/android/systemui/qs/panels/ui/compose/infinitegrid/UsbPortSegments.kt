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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.ext.settings.UsbPortSecurity
import androidx.compose.animation.animateColorAsState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.qs.panels.ui.compose.glassRim
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.tiles.UsbPortState
import com.android.systemui.qs.tiles.UsbPortTile
import com.android.systemui.res.R

/** The mode of the port, and the one that is being switched to, for as long as this is shown. */
@Composable
private fun keepUsbPortState() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        UsbPortState.acquire(context)
        onDispose { UsbPortState.release(context) }
    }
}

/** More room left and right of what is in the USB-C port tile, which the handle runs under. */
@Composable
internal fun Modifier.usbContentPadding(spec: TileSpec): Modifier =
    if (spec.spec == UsbPortTile.TILE_SPEC) padding(horizontal = 8.dp) else this

/**
 * The handle of the USB-C port tile: a segment of the tile, one fifth of its width, under what is
 * written in it. It stays inside the border, with a margin, and its outer corners follow the
 * corners of the tile: at the first mode it is the left end, at the last mode the right end.
 *
 * It moves from one mode to the next by stretching: the side it moves towards runs ahead, the
 * other side follows, and it settles. Its color is that of the security level of the mode and
 * fades into the next one, and it pulses while the port is switching.
 *
 * Two small icons at the bottom show what the mode lets through: charging and data.
 */
@Composable
internal fun Modifier.usbIndicator(spec: TileSpec, iconOnly: Boolean = false): Modifier {
    if (spec.spec != UsbPortTile.TILE_SPEC) return this
    keepUsbPortState()
    // Until the first read of the mode, take it from the settings: no slide at the start
    val context = LocalContext.current
    val shown =
        when {
            UsbPortState.hasPending -> UsbPortState.pending
            UsbPortState.mode != -1 -> UsbPortState.mode
            else -> UsbPortState.read(context)
        }
    val modes = UsbPortTile.MODES
    // A tile of one cell has room for two states only: data off (whichever protected mode it is
    // in) and data on. A wider tile shows all of the modes.
    val cellCount = if (iconOnly) 2 else modes.size
    val index =
        if (iconOnly) {
            if (shown == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) 1 else 0
        } else {
            modes.indexOf(shown).coerceAtLeast(0)
        }
    // The handle travels from one mode to the next: the edge it moves towards goes first, the other
    // edge follows a moment later, so it stretches on the way and then draws back together. The
    // further it goes, the longer it takes.
    val leadingEdge = remember { Animatable(index.toFloat()) }
    val trailingEdge = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index) {
        val distance = kotlin.math.abs(index - leadingEdge.value)
        if (distance < 0.01f) return@LaunchedEffect
        val duration = 360 + (distance * 90).toInt()
        launch {
            leadingEdge.animateTo(
                index.toFloat(),
                tween(duration, easing = FastOutSlowInEasing),
            )
        }
        launch {
            delay(110)
            trailingEdge.animateTo(
                index.toFloat(),
                tween(duration, easing = FastOutSlowInEasing),
            )
        }
    }
    val color by
        animateColorAsState(
            Color(UsbPortTile.riskColor(shown)),
            animationSpec = tween(450),
            label = "usbIndicatorColor",
        )
    val pulse by
        rememberInfiniteTransition(label = "usbIndicatorPulse")
            .animateFloat(
                initialValue = 1f,
                targetValue = .55f,
                animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
                label = "usbIndicatorAlpha",
            )
    val alpha = if (UsbPortState.hasPending) pulse else 1f
    // The tile is round at the corners as the other tiles are, more when it is off
    val cornerRadius by
        animateDpAsState(
            if (shown == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
                CommonTileDefaults.ActiveTileCornerRadius
            } else {
                CommonTileDefaults.InactiveTileCornerRadius
            },
            label = "usbIndicatorCorner",
        )
    val chargeAlpha by
        animateFloatAsState(
            if (shown == UsbPortSecurity.MODE_ALL_PORTS_DISABLED) .25f else 1f,
            label = "usbChargeAlpha",
        )
    val dataAlpha by
        animateFloatAsState(
            when (shown) {
                UsbPortSecurity.MODE_ALL_PORTS_ENABLED -> 1f
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED,
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU -> .6f
                else -> .25f
            },
            label = "usbDataAlpha",
        )
    val iconColor = MaterialTheme.colorScheme.onSurface
    return drawWithContent {
        // Room all around, so that nothing of the handle is cut by the border of the tile
        val margin = 6.dp.toPx()
        val innerWidth = size.width - 2 * margin
        val segmentWidth = innerWidth / cellCount
        val left = margin + minOf(leadingEdge.value, trailingEdge.value) * segmentWidth
        val right = margin + (maxOf(leadingEdge.value, trailingEdge.value) + 1f) * segmentWidth
        val top = margin
        val bottom = size.height - margin

        // The corners of the tile, smaller by the margin, and no more than half of the height
        val tileCorner = minOf(cornerRadius.toPx(), size.height / 2f)
        val outerCorner = (tileCorner - margin).coerceAtLeast(2.dp.toPx())
        val innerCorner = 8.dp.toPx()
        // The side that is at the end of the tile follows the tile, the other sides are softer
        val endOfLeft = (1f - (left - margin) / segmentWidth).coerceIn(0f, 1f)
        val endOfRight = (1f - (size.width - margin - right) / segmentWidth).coerceIn(0f, 1f)
        val leftCorner = innerCorner + (outerCorner - innerCorner) * endOfLeft
        val rightCorner = innerCorner + (outerCorner - innerCorner) * endOfRight

        // The segmented glass of the tile: one cell for each mode, with a thin rim and a faint
        // fill. Only the cell of the mode is lit, below.
        val gap = 2.dp.toPx()
        (0 until cellCount).forEach { cell ->
            val cellLeft = margin + cell * segmentWidth + gap / 2f
            val cellRight = margin + (cell + 1) * segmentWidth - gap / 2f
            val leftRadius = if (cell == 0) outerCorner else innerCorner
            val rightRadius = if (cell == cellCount - 1) outerCorner else innerCorner
            val cellPath =
                Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = cellLeft,
                            top = top,
                            right = cellRight,
                            bottom = bottom,
                            topLeftCornerRadius = CornerRadius(leftRadius),
                            topRightCornerRadius = CornerRadius(rightRadius),
                            bottomRightCornerRadius = CornerRadius(rightRadius),
                            bottomLeftCornerRadius = CornerRadius(leftRadius),
                        )
                    )
                }
            drawPath(cellPath, iconColor.copy(alpha = .05f))
            drawPath(
                cellPath,
                iconColor.copy(alpha = .16f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
            )
        }

        val segment =
            Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        topLeftCornerRadius = CornerRadius(leftCorner),
                        topRightCornerRadius = CornerRadius(rightCorner),
                        bottomRightCornerRadius = CornerRadius(rightCorner),
                        bottomLeftCornerRadius = CornerRadius(leftCorner),
                    )
                )
            }
        drawPath(
            segment,
            // The color of the security level of the mode, strong, a little lighter at the top
            Brush.verticalGradient(
                listOf(
                    lerp(color, Color.White, .2f).copy(alpha = .95f * alpha),
                    color.copy(alpha = .85f * alpha),
                )
            ),
        )

        drawContent()

        // Charging and data, small, at the bottom right
        val unit = 1.dp.toPx()
        val baseY = size.height - 10 * unit - 12 * unit
        val dataX = size.width - 14 * unit - 10 * unit
        val chargeX = dataX - 8 * unit - 8 * unit
        drawPath(
            Path().apply {
                // A bolt, 8 x 12
                moveTo(chargeX + 5.5f * unit, baseY)
                lineTo(chargeX, baseY + 7 * unit)
                lineTo(chargeX + 3.5f * unit, baseY + 7 * unit)
                lineTo(chargeX + 2.5f * unit, baseY + 12 * unit)
                lineTo(chargeX + 8 * unit, baseY + 4.5f * unit)
                lineTo(chargeX + 4.5f * unit, baseY + 4.5f * unit)
                close()
            },
            iconColor.copy(alpha = chargeAlpha),
        )
        drawPath(
            Path().apply {
                // Two arrows, up and down, for data, 10 x 12
                moveTo(dataX + 2.5f * unit, baseY)
                lineTo(dataX + 5 * unit, baseY + 4 * unit)
                lineTo(dataX + 3.4f * unit, baseY + 4 * unit)
                lineTo(dataX + 3.4f * unit, baseY + 12 * unit)
                lineTo(dataX + 1.6f * unit, baseY + 12 * unit)
                lineTo(dataX + 1.6f * unit, baseY + 4 * unit)
                lineTo(dataX, baseY + 4 * unit)
                close()
                moveTo(dataX + 7.5f * unit, baseY + 12 * unit)
                lineTo(dataX + 5 * unit, baseY + 8 * unit)
                lineTo(dataX + 6.6f * unit, baseY + 8 * unit)
                lineTo(dataX + 6.6f * unit, baseY)
                lineTo(dataX + 8.4f * unit, baseY)
                lineTo(dataX + 8.4f * unit, baseY + 8 * unit)
                lineTo(dataX + 10 * unit, baseY + 8 * unit)
                close()
            },
            iconColor.copy(alpha = dataAlpha),
        )
    }
}

/**
 * The USB-C port tile two cells tall or wide: a segment for each mode, of which only the current one
 * is filled. A tap picks a mode, a long press opens the dialog.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UsbPortSegments(tile: TileViewModel, vertical: Boolean, modifier: Modifier = Modifier) {
    DisposableEffect(tile) {
        val token = Any()
        tile.startListening(token)
        onDispose { tile.stopListening(token) }
    }
    keepUsbPortState()
    val shown = if (UsbPortState.hasPending) UsbPortState.pending else UsbPortState.mode
    val usbTile = tile.qsTile as? UsbPortTile
    val colors = LocalAndroidColorScheme.current
    val theme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val segmentShape = RoundedCornerShape(18.dp)

    // The lit part travels from one mode to the next like the handle of the small tile: the edge
    // it moves towards goes first, the other one follows, and it stretches on the way
    val modeCount = UsbPortTile.MODES.size
    val modeIndex = UsbPortTile.MODES.indexOf(shown).coerceAtLeast(0)
    // The most open mode is on top in the tall form
    val position = if (vertical) modeCount - 1 - modeIndex else modeIndex
    val leadingEdge = remember { Animatable(position.toFloat()) }
    val trailingEdge = remember { Animatable(position.toFloat()) }
    LaunchedEffect(position) {
        val distance = kotlin.math.abs(position - leadingEdge.value)
        if (distance < 0.01f) return@LaunchedEffect
        val duration = 360 + (distance * 90).toInt()
        launch {
            leadingEdge.animateTo(position.toFloat(), tween(duration, easing = FastOutSlowInEasing))
        }
        launch {
            delay(110)
            trailingEdge.animateTo(position.toFloat(), tween(duration, easing = FastOutSlowInEasing))
        }
    }
    // The lit part is in the color of the security level of the mode, which fades into the next
    // one, and what is written on it is dark or light to be read on it
    val litColor by
        animateColorAsState(
            Color(UsbPortTile.riskColor(shown)),
            animationSpec = tween(450),
            label = "usbSegmentsLit",
        )
    val onLit = if (litColor.luminance() > 0.5f) Color(0xFF1F1F1F) else Color.White

    @Composable
    fun Segment(mode: Int, segmentModifier: Modifier) {
        val isCurrent = mode == shown
        val text by
            animateColorAsState(
                if (isCurrent) onLit else theme.onSurface,
                animationSpec = tween(300),
                label = "usbSegmentText",
            )
        val name = stringResource(shortNameOf(mode))
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                segmentModifier
                    .clip(segmentShape)
                    .combinedClickable(
                        role = Role.RadioButton,
                        onClick = { usbTile?.select(mode) },
                        onLongClick = { tile.settingsClick(null) },
                    )
                    .semantics {
                        selected = isCurrent
                        contentDescription = name
                    },
        ) {
            Text(
                text = name,
                color = text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }

    val container =
        modifier
            .fillMaxSize()
            .clip(shape)
            .glassRim(shape)
            .background(colors.surfaceEffect1)
            .drawBehind {
                // The lit part, under the names of the modes
                val pad = 3.dp.toPx()
                val from = minOf(leadingEdge.value, trailingEdge.value)
                val to = maxOf(leadingEdge.value, trailingEdge.value) + 1f
                val corner = CornerRadius(18.dp.toPx())
                if (vertical) {
                    val cell = (size.height - 2 * pad) / modeCount
                    drawRoundRect(
                        Brush.verticalGradient(listOf(lerp(litColor, Color.White, .2f), litColor)),
                        topLeft = Offset(pad, pad + from * cell),
                        size = Size(size.width - 2 * pad, (to - from) * cell),
                        cornerRadius = corner,
                    )
                } else {
                    val cell = (size.width - 2 * pad) / modeCount
                    drawRoundRect(
                        Brush.verticalGradient(listOf(lerp(litColor, Color.White, .2f), litColor)),
                        topLeft = Offset(pad + from * cell, pad),
                        size = Size((to - from) * cell, size.height - 2 * pad),
                        cornerRadius = corner,
                    )
                }
            }
            .padding(3.dp)
    if (vertical) {
        // The most open mode on top, like a level
        Column(modifier = container, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            UsbPortTile.MODES.asReversed().forEach { mode ->
                Segment(mode, Modifier.weight(1f).fillMaxWidth())
            }
        }
    } else {
        Row(modifier = container, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            UsbPortTile.MODES.forEach { mode ->
                Segment(mode, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

private fun shortNameOf(mode: Int): Int =
    when (mode) {
        UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> R.string.qs_usb_port_off_short
        UsbPortSecurity.MODE_CHARGING_ONLY -> R.string.qs_usb_port_charging_short
        UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED -> R.string.qs_usb_port_locked_short
        UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU -> R.string.qs_usb_port_locked_afu_short
        else -> R.string.qs_usb_port_on_short
    }
