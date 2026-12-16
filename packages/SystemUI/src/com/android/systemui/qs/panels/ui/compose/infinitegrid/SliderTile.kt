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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.panels.ui.viewmodel.VolumeSliderViewModel
import com.android.systemui.res.R
import com.android.systemui.util.policy.PolicyRestriction
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SliderCornerRadius = 28.dp
private val SliderIconPadding = 14.dp
private val SliderIconSize = 24.dp
private val AutoButtonSize = 30.dp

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

    Box(modifier) {
        TileSlider(
            fraction = fraction,
            vertical = vertical,
            iconRes = BrightnessSliderViewModel.getIconForPercentage(fraction * 100),
            label = stringResource(R.string.quick_settings_brightness_slider_label),
            onChange = { value ->
                val policy = restriction
                if (policy is PolicyRestriction.Restricted) {
                    viewModel.showPolicyRestrictionDialog(policy)
                } else {
                    viewModel.emitBrightnessTouchForFalsing()
                    coroutineScope.launch { viewModel.onDrag(Drag.Dragging(brightnessAt(value))) }
                }
            },
            onChangeFinished = { value ->
                if (restriction !is PolicyRestriction.Restricted) {
                    coroutineScope.launch { viewModel.onDrag(Drag.Stopped(brightnessAt(value))) }
                }
            },
        )
        if (viewModel.autoBrightnessAvailable) {
            val isAuto = viewModel.autoBrightnessEnabled
            val description = stringResource(R.string.qs_slider_auto_brightness)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(if (vertical) Alignment.TopCenter else Alignment.CenterEnd)
                        .padding(8.dp)
                        .size(AutoButtonSize)
                        .clip(CircleShape)
                        .background(
                            if (isAuto) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = .7f)
                            }
                        )
                        .clickable(onClickLabel = description) {
                            coroutineScope.launch { viewModel.setAutoBrightness(!isAuto) }
                        }
                        .semantics { contentDescription = description },
            ) {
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
                    color =
                        if (isAuto) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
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
        iconRes =
            when (state.stream) {
                AudioManager.STREAM_VOICE_CALL -> R.drawable.ic_call
                AudioManager.STREAM_RING -> R.drawable.ic_ring_volume
                AudioManager.STREAM_ALARM -> R.drawable.ic_volume_alarm
                else ->
                    if (state.volume == 0) {
                        R.drawable.ic_volume_media_mute
                    } else {
                        R.drawable.ic_volume_media
                    }
            },
        label = stringResource(R.string.quick_settings_volume_slider_label),
        onChange = setVolume,
        onChangeFinished = setVolume,
        modifier = modifier,
    )
}

/**
 * A tile filled from the bottom, or from the start, up to [fraction]. A touch jumps to the value at
 * its position, and the value then follows the finger.
 */
@Composable
private fun TileSlider(
    fraction: Float,
    vertical: Boolean,
    iconRes: Int,
    label: String,
    onChange: (Float) -> Unit,
    onChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: fraction
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnChangeFinished by rememberUpdatedState(onChangeFinished)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fillColor = MaterialTheme.colorScheme.primary
    val isIconFilled = shown > if (vertical) .2f else .15f

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(SliderCornerRadius))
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
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint =
                if (isIconFilled) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            modifier =
                Modifier.align(if (vertical) Alignment.BottomCenter else Alignment.CenterStart)
                    .padding(SliderIconPadding)
                    .size(SliderIconSize),
        )
    }
}
