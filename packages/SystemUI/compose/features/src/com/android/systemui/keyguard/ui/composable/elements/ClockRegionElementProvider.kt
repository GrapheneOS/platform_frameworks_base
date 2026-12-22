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

package com.android.systemui.keyguard.ui.composable.elements

import androidx.compose.ui.platform.LocalContext
import com.android.internal.policy.SystemBarUtils
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import com.android.systemui.cocoon.CocoonLockscreenState
import android.content.Context
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ElementContentScope
import com.android.systemui.Flags
import com.android.systemui.customization.clocks.R as clocksR
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.depthwallpaper.DepthWallpaperRepository
import com.android.systemui.deviceentry.domain.interactor.DeviceEntryInteractor
import com.android.systemui.keyguard.ui.composable.modifier.depthCutout
import com.android.systemui.keyguard.ui.viewmodel.KeyguardClockViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardSmartspaceViewModel
import com.android.systemui.plugins.keyguard.VRectF
import com.android.systemui.plugins.keyguard.ui.composable.elements.BaseLockscreenElement.ElementSource
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElement
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Clock
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Smartspace
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementProvider
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope.Companion.LockscreenElement
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import dagger.Lazy
import javax.inject.Inject

/** How small the clock gets to make room for cards. */
private const val SHRUNK_CLOCK = 0.3f

@SysUISingleton
/** Provides default clock regions, if not overridden by the clock itself */
class ClockRegionElementProvider
@Inject
constructor(
    @param:ShadeDisplayAware private val context: Context,
    private val keyguardClockViewModel: KeyguardClockViewModel,
    private val keyguardSmartspaceViewModel: KeyguardSmartspaceViewModel,
    private val deviceEntryInteractor: Lazy<DeviceEntryInteractor>,
    private val depthWallpaperRepository: DepthWallpaperRepository,
    private val cocoonState: CocoonLockscreenState? = null,
) : LockscreenElementProvider {
    override val elements: List<LockscreenElement> by lazy {
        listOf(SmallClockRegionElement(), LargeClockRegionElement())
    }

    private inner class SmallClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Small
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val shouldDateWeatherBeBelowSmallClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowSmallClock
                    .collectAsStateWithLifecycle()
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.smallClockBounds
                    .collectAsStateWithLifecycle()

            val clockXPadding = dimensionResource(clocksR.dimen.small_clock_horizontal_padding)
            val smartspaceXPadding = dimensionResource(R.dimen.smartspace_padding_horizontal)
            val clockTopPadding = dimensionResource(R.dimen.keyguard_clock_top_margin)

            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = clockTopPadding),
                ) {
                    with(LocalDensity.current) {
                        LockscreenElement(
                            Clock.Small,
                            Modifier.padding(horizontal = clockXPadding)
                                .widthIn(min = clockBounds.width.toDp())
                                .heightIn(
                                    min = clockBounds.height.toDp(),
                                    max = dimensionResource(clocksR.dimen.small_clock_height),
                                ),
                        )
                    }

                    if (!shouldDateWeatherBeBelowSmallClock) {
                        LockscreenElement(
                            Smartspace.DWA.SmallClock.Column,
                            Modifier.padding(horizontal = smartspaceXPadding),
                        )
                    }
                }

                if (shouldDateWeatherBeBelowSmallClock) {
                    LockscreenElement(
                        Smartspace.DWA.SmallClock.Row,
                        Modifier.padding(horizontal = smartspaceXPadding),
                    )
                }
                if (keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                    LockscreenElement(Smartspace.Cards)
                } else if (Flags.flexiglassAospSliceView()) {
                    LockscreenElement(Smartspace.SliceView)
                }
            }
        }
    }

    private inner class LargeClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Large
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val shouldDateWeatherBeBelowLargeClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowLargeClock
                    .collectAsStateWithLifecycle()
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.largeClockBounds
                    .collectAsStateWithLifecycle()

            val depthMask by depthWallpaperRepository.mask.collectAsStateWithLifecycle()
            // The clock makes room for Cocoon's cards. The depth effect would not line up with a
            // clock that has moved, so it pauses meanwhile.
            // The clock size from Settings, in percent.
            val sizeContext = LocalContext.current
            var sizePercent by remember { mutableIntStateOf(ExtSettings.LOCKSCREEN_CLOCK_SIZE.get(sizeContext)) }
            DisposableEffect(sizeContext) {
                val observer =
                    object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            sizePercent = ExtSettings.LOCKSCREEN_CLOCK_SIZE.get(sizeContext)
                        }
                    }
                sizeContext.contentResolver.registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.LOCKSCREEN_CLOCK_SIZE),
                    false,
                    observer,
                )
                onDispose { sizeContext.contentResolver.unregisterContentObserver(observer) }
            }
            val baseScale = sizePercent.coerceIn(70, 130) / 100f
            var clockAt by remember { mutableStateOf(Offset.Zero) }
            var clockSize by remember { mutableStateOf(IntSize.Zero) }
            var dateAt by remember { mutableStateOf(Offset.Zero) }
            var dateHeight by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val smallClockStart =
                with(density) {
                    dimensionResource(clocksR.dimen.clock_padding_start).toPx()
                }
            val smallClockTop =
                SystemBarUtils.getStatusBarHeight(LocalContext.current) +
                    with(density) { dimensionResource(R.dimen.keyguard_clock_top_margin).toPx() }
            // Where the top card is. The clock shrinks just far enough that its bottom stays above
            // it, and not at all while there is room.
            val cardsTop = cocoonState?.cardsTop?.collectAsStateWithLifecycle()?.value ?: Float.MAX_VALUE
            val room =
                run {
                    // The date and weather chip follows the clock, so it is kept clear too.
                    val gap = with(density) { (12 + 64).dp.toPx() }
                    val fullBottom = clockAt.y + clockSize.height
                    val smallBottom = smallClockTop + clockSize.height * SHRUNK_CLOCK
                    val target = cardsTop - gap
                    if (clockSize.height == 0 || target >= fullBottom) 0f
                    else ((fullBottom - target) / (fullBottom - smallBottom).coerceAtLeast(1f))
                        .coerceIn(0f, 1f)
                }
            // With the cards reaching up past the small clock, the clock is gone altogether
            val clockAlpha =
                run {
                    val smallBottom = smallClockTop + clockSize.height * SHRUNK_CLOCK
                    // Gone as soon as the cards come within reach of the small clock
                    val over = smallBottom + with(density) { 24.dp.toPx() } - cardsTop
                    if (clockSize.height == 0) 1f
                    else (1f - over / with(density) { 16.dp.toPx() }).coerceIn(0f, 1f)
                }
            val shownAlpha by animateFloatAsState(clockAlpha, spring(stiffness = Spring.StiffnessMedium))
            // Eased, so that the clock glides back when cards are taken away.
            val cardsProgress by
                animateFloatAsState(room, spring(stiffness = Spring.StiffnessMediumLow))
            val depthCutout = Modifier.depthCutout(depthMask.takeIf { cardsProgress == 0f })
            // With cards in its way the clock shrinks to 30% and goes where the small clock
            // rests, and the date moves beside it.
            val dateGap =
                with(density) { dimensionResource(R.dimen.smartspace_padding_horizontal).toPx() }
            val shrink =
                Modifier.onGloballyPositioned {
                        clockAt = it.positionInRoot()
                        clockSize = it.size
                    }
                    .graphicsLayer {
                        alpha = shownAlpha
                        val scale = baseScale + (SHRUNK_CLOCK - baseScale) * cardsProgress
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                        // The size setting keeps the clock centred and its bottom edge where it
                        // was, so the date chip below it is never covered.
                        val rest = 1f - cardsProgress
                        translationX =
                            (smallClockStart - clockAt.x) * cardsProgress +
                                (1f - baseScale) * clockSize.width / 2f * rest
                        translationY =
                            (smallClockTop - clockAt.y) * cardsProgress +
                                (1f - baseScale) * clockSize.height * rest
                    }
            val moveDate =
                Modifier.onGloballyPositioned {
                        dateAt = it.positionInRoot()
                        dateHeight = it.size.height
                    }
                    .graphicsLayer {
                        alpha = shownAlpha
                        // Beside the clock as it is now, which is partly shrunk on the way
                        val now = baseScale + (SHRUNK_CLOCK - baseScale) * cardsProgress
                        val x = smallClockStart + clockSize.width * now + dateGap
                        val middle = (clockSize.height * now - dateHeight) / 2f
                        val y = smallClockTop + middle.coerceAtLeast(0f)
                        translationX = (x - dateAt.x) * cardsProgress
                        translationY = (y - dateAt.y) * cardsProgress
                    }

            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Top,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = dimensionResource(R.dimen.keyguard_clock_top_margin)),
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!shouldDateWeatherBeBelowLargeClock) {
                        LockscreenElement(
                            Smartspace.DWA.LargeClock.Above,
                            // Aligns the date with the content of the smartspace cards below it,
                            // like the date that's below the small clock.
                            Modifier.padding(
                                    horizontal =
                                        dimensionResource(R.dimen.smartspace_padding_horizontal)
                                )
                                .then(moveDate),
                        )
                    }

                    if (keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                        LockscreenElement(
                            Smartspace.Cards,
                            // Always reserve space for smartspace cards, even if they're not
                            // visible. This keeps the clock position stable when smartspace
                            // enters/exits.
                            Modifier.heightIn(
                                min = dimensionResource(clocksR.dimen.enhanced_smartspace_height)
                            ),
                        )
                    } else if (Flags.flexiglassAospSliceView()) {
                        LockscreenElement(Smartspace.SliceView)
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    with(LocalDensity.current) {
                        LockscreenElement(
                            Clock.Large,
                            Modifier.widthIn(min = clockBounds.width.toDp())
                                .heightIn(min = clockBounds.height.toDp())
                                .then(shrink)
                                .then(depthCutout)
                                .pointerInput(deviceEntryInteractor) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                                        if (down.type == PointerType.Mouse) {
                                            val up =
                                                waitForUpOrCancellation(
                                                    pass = PointerEventPass.Initial
                                                )
                                            if (
                                                up != null &&
                                                    (up.position - down.position).getDistance() <
                                                        viewConfiguration.touchSlop
                                            ) {
                                                up.consume()
                                                deviceEntryInteractor
                                                    .get()
                                                    .attemptDeviceEntry("Clock clicked")
                                            }
                                        }
                                    }
                                },
                        )
                    }
                    if (shouldDateWeatherBeBelowLargeClock) {
                        LockscreenElement(Smartspace.DWA.LargeClock.Below, moveDate)
                    }
                }
            }
        }
    }
}
