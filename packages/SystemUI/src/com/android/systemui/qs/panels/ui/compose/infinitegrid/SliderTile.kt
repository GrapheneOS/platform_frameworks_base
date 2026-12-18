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

import android.media.AudioManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.panels.ui.compose.OnSunnyColor
import com.android.systemui.qs.panels.ui.compose.SunnyColor
import com.android.systemui.qs.panels.ui.compose.glassRim
import com.android.systemui.qs.panels.ui.viewmodel.VolumeSliderViewModel
import com.android.systemui.res.R
import com.android.systemui.util.policy.PolicyRestriction
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private const val VerticalSliderWidth = .85f
private val SliderIconPadding = 14.dp
private val SliderIconSize = 24.dp
private val SunSize = 44.dp
private val SunCoreSize = 26.dp
private val SunRayStart = 16.dp
private val SunRayEnd = 20.dp
private val SunRayWidth = 2.dp
private val SunPadding = 6.dp
private const val MIN_SUN_RAYS = 4
private const val MAX_SUN_RAYS = 12

/** The brightness slider tile, with the button for adaptive brightness. */
@Composable
fun BrightnessSliderTile(
    viewModelFactory: BrightnessSliderViewModel.Factory,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel =
        rememberViewModel(traceName = "BrightnessSliderTile") {
            viewModelFactory.create(supportsMirroring = false)
        }
    val restriction by
        viewModel.policyRestriction.collectAsStateWithLifecycle(
            initialValue = PolicyRestriction.NoRestriction
        )
    val coroutineScope = rememberCoroutineScope()
    val min = viewModel.minBrightness.value
    val range = (viewModel.maxBrightness.value - min).coerceAtLeast(1)
    val current = viewModel.currentBrightness.value
    val fraction = ((current - min).toFloat() / range).coerceIn(0f, 1f)

    fun brightnessAt(value: Float) = GammaBrightness(min + (value * range).roundToInt())

    val isAutoAvailable = viewModel.autoBrightnessAvailable
    val isAuto = viewModel.autoBrightnessEnabled
    val description = stringResource(R.string.qs_slider_auto_brightness)

    TileSlider(
        fraction = fraction,
        vertical = vertical,
        label = stringResource(R.string.quick_settings_brightness_slider_label),
        onChange = { value ->
            val policy = restriction
            if (policy is PolicyRestriction.Restricted) {
                viewModel.showPolicyRestrictionDialog(policy)
            } else {
                viewModel.emitBrightnessTouchForFalsing()
                coroutineScope.launch {
                    // Moving the slider is a manual choice: auto-brightness goes off, so that the
                    // value you set is the one that stays
                    if (isAuto) viewModel.setAutoBrightness(false)
                    viewModel.onDrag(Drag.Dragging(brightnessAt(value)))
                }
            }
        },
        onChangeFinished = { value ->
            if (restriction !is PolicyRestriction.Restricted) {
                coroutineScope.launch {
                    if (isAuto) viewModel.setAutoBrightness(false)
                    viewModel.onDrag(Drag.Stopped(brightnessAt(value)))
                }
            }
        },
        modifier = modifier,
    ) { shown ->
        SunIcon(
            brightness = shown,
            rayColor = SunnyColor,
            modifier =
                Modifier.align(if (vertical) Alignment.BottomCenter else Alignment.CenterEnd)
                    .padding(SunPadding)
                    .size(SunSize)
                    .thenIf(isAutoAvailable) {
                        Modifier.clip(CircleShape)
                            .clickable(onClickLabel = description) {
                                coroutineScope.launch { viewModel.setAutoBrightness(!isAuto) }
                            }
                            .semantics { contentDescription = description }
                    },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(SunCoreSize).background(SunnyColor, CircleShape),
            ) {
                if (isAutoAvailable) {
                    Text(
                        text =
                            stringResource(
                                if (isAuto) {
                                    R.string.qs_slider_auto_letter
                                } else {
                                    R.string.qs_slider_manual_letter
                                }
                            ),
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSunnyColor,
                    )
                }
            }
        }
    }
}

/** A sun with more rays the brighter it is, around [core]. */
@Composable
private fun SunIcon(
    brightness: Float,
    rayColor: Color,
    modifier: Modifier = Modifier,
    core: @Composable () -> Unit,
) {
    val rays = MIN_SUN_RAYS + (brightness * (MAX_SUN_RAYS - MIN_SUN_RAYS)).roundToInt()
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier.drawBehind {
                val start = SunRayStart.toPx()
                val end = SunRayEnd.toPx()
                repeat(rays) { ray ->
                    // The first ray points up
                    val angle = (2 * PI * ray / rays - PI / 2).toFloat()
                    val direction = Offset(cos(angle), sin(angle))
                    drawLine(
                        color = rayColor,
                        start = center + direction * start,
                        end = center + direction * end,
                        strokeWidth = SunRayWidth.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            },
    ) {
        core()
    }
}

/** A speaker with one to three waves for the volume, or crossed out when muted. */
@Composable
private fun SpeakerIcon(volume: Float, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        // Drawn on a 24 by 24 grid, like the icons
        val unit = size.minDimension / 24f
        val speaker =
            Path().apply {
                moveTo(2 * unit, 9 * unit)
                lineTo(6 * unit, 9 * unit)
                lineTo(11 * unit, 4 * unit)
                lineTo(11 * unit, 20 * unit)
                lineTo(6 * unit, 15 * unit)
                lineTo(2 * unit, 15 * unit)
                close()
            }
        drawPath(speaker, color)

        fun line(from: Offset, to: Offset) =
            drawLine(color, from, to, strokeWidth = 2 * unit, cap = StrokeCap.Round)

        if (volume <= 0f) {
            line(Offset(15 * unit, 9 * unit), Offset(21 * unit, 15 * unit))
            line(Offset(21 * unit, 9 * unit), Offset(15 * unit, 15 * unit))
        } else {
            val waves = ceil(volume * 3).toInt().coerceIn(1, 3)
            repeat(waves) { wave ->
                val radius = (3.5f + 3f * wave) * unit
                drawArc(
                    color = color,
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(11 * unit - radius, 12 * unit - radius),
                    size = Size(2 * radius, 2 * radius),
                    style = Stroke(width = 2 * unit, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** The volume slider tile, of media or of the stream in use. */
@Composable
fun VolumeSliderTile(
    viewModelFactory: VolumeSliderViewModel.Factory,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel = rememberViewModel(traceName = "VolumeSliderTile") { viewModelFactory.create() }
    val coroutineScope = rememberCoroutineScope()
    val state = viewModel.state
    val range = (state.maxVolume - state.minVolume).coerceAtLeast(1)
    val currentState by rememberUpdatedState(state)

    // Read the state when called: the slider may hold on to an earlier instance of this lambda
    val setVolume: (Float) -> Unit =
        remember(viewModel) {
            { value ->
                val latest = currentState
                val steps = (latest.maxVolume - latest.minVolume).coerceAtLeast(1)
                val volume = latest.minVolume + (value * steps).roundToInt()
                coroutineScope.launch { viewModel.setVolume(latest.stream, volume) }
            }
        }

    TileSlider(
        fraction = ((state.volume - state.minVolume).toFloat() / range).coerceIn(0f, 1f),
        vertical = vertical,
        label = stringResource(R.string.quick_settings_volume_slider_label),
        onChange = setVolume,
        onChangeFinished = setVolume,
        modifier = modifier,
    ) { shown ->
        val isIconFilled = shown > if (vertical) .2f else .15f
        val tint =
            if (isIconFilled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        val iconModifier =
            Modifier.align(if (vertical) Alignment.BottomCenter else Alignment.CenterStart)
                .padding(SliderIconPadding)
                .size(SliderIconSize)
        val isMuted = shown <= 0f
        val streamIcon =
            when (state.stream) {
                AudioManager.STREAM_VOICE_CALL -> R.drawable.ic_call
                AudioManager.STREAM_RING ->
                    if (isMuted) R.drawable.ic_ring_volume_off else R.drawable.ic_ring_volume
                AudioManager.STREAM_ALARM ->
                    if (isMuted) R.drawable.ic_volume_alarm_mute else R.drawable.ic_volume_alarm
                else -> null
            }
        if (streamIcon == null) {
            SpeakerIcon(volume = shown, color = tint, modifier = iconModifier)
        } else {
            Icon(
                painter = painterResource(streamIcon),
                contentDescription = null,
                tint = tint,
                modifier = iconModifier,
            )
        }
    }
}

/**
 * A tile filled from the bottom, or from the start, up to [fraction]. A touch jumps to the value at
 * its position, and the value then follows the finger.
 */
@Composable
private fun TileSlider(
    fraction: Float,
    vertical: Boolean,
    label: String,
    onChange: (Float) -> Unit,
    onChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.(shown: Float) -> Unit,
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: fraction
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnChangeFinished by rememberUpdatedState(onChangeFinished)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fillColor = MaterialTheme.colorScheme.primary

    // The overlay is beside the track, not inside it, so a button in it doesn't move the slider
    Box(modifier, contentAlignment = Alignment.Center) {
        // An upright slider is narrower than its place in the grid
        Box(Modifier.fillMaxWidth(if (vertical) VerticalSliderWidth else 1f).fillMaxHeight()) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(percent = 50))
                        .glassRim(RoundedCornerShape(percent = 50))
                        .background(LocalAndroidColorScheme.current.surfaceEffect1)
                        .drawBehind {
                            if (vertical) {
                                val height = this.size.height * shown
                                drawRect(
                                    fillColor,
                                    topLeft = Offset(0f, this.size.height - height),
                                    size = Size(this.size.width, height),
                                )
                            } else {
                                val width = this.size.width * shown
                                drawRect(
                                    fillColor,
                                    topLeft = Offset(if (isRtl) this.size.width - width else 0f, 0f),
                                    size = Size(width, this.size.height),
                                )
                            }
                        }
                        .pointerInput(vertical, isRtl) {
                            fun valueAt(position: Offset): Float {
                                val value =
                                    when {
                                        // Up is more on a vertical slider
                                        vertical -> 1f - position.y / size.height
                                        isRtl -> 1f - position.x / size.width
                                        else -> position.x / size.width
                                    }
                                return value.coerceIn(0f, 1f)
                            }

                            fun update(change: PointerInputChange) {
                                // Keep the panel and the pages from scrolling along
                                change.consume()
                                val value = valueAt(change.position)
                                dragged = value
                                currentOnChange(value)
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown()
                                update(down)
                                drag(down.id) { update(it) }
                                dragged?.let { currentOnChangeFinished(it) }
                                dragged = null
                            }
                        }
                        .semantics {
                            contentDescription = label
                            progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                            setProgress {
                                currentOnChangeFinished(it.coerceIn(0f, 1f))
                                true
                            }
                        }
            )
            overlay(shown)
        }
    }
}
