/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.brightness.ui.viewmodel

import android.content.Context
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.FloatRange
import androidx.annotation.StringRes
import com.android.systemui.brightness.domain.interactor.BrightnessMirrorShowingInteractor
import com.android.systemui.brightness.domain.interactor.BrightnessPolicyEnforcementInteractor
import com.android.systemui.brightness.domain.interactor.ScreenBrightnessInteractor
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.classifier.Classifier
import com.android.systemui.classifier.domain.interactor.FalsingInteractor
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.shared.model.asIcon
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.settings.UserTracker
import com.android.systemui.graphics.ImageLoader
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.lifecycle.HydratedActivatable
import com.android.systemui.res.R
import com.android.systemui.settings.brightness.ui.BrightnessWarningToast
import com.android.systemui.util.policy.PolicyRestriction
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * View Model for a brightness slider.
 *
 * If this brightness slider supports mirroring (show on top of current activity while dragging),
 * then:
 * * [showMirror] will be true while dragging
 * * [BrightnessMirrorShowingInteractor.isShowing] will track if the mirror should show (for (other
 *   parts of SystemUI to act accordingly).
 */
class BrightnessSliderViewModel
@AssistedInject
constructor(
    private val screenBrightnessInteractor: ScreenBrightnessInteractor,
    private val brightnessPolicyEnforcementInteractor: BrightnessPolicyEnforcementInteractor,
    val hapticsViewModelFactory: SliderHapticsViewModel.Factory,
    private val brightnessMirrorShowingInteractorLazy: Lazy<BrightnessMirrorShowingInteractor>,
    private val falsingInteractor: FalsingInteractor,
    @Assisted val supportsMirroring: Boolean,
    private val brightnessWarningToast: BrightnessWarningToast,
    private val imageLoader: ImageLoader,
    @Application private val applicationContext: Context,
    private val userTracker: UserTracker,
) : HydratedActivatable() {

    init {
        if (supportsMirroring) {
            // Create eagerly only if supported
            brightnessMirrorShowingInteractorLazy.get()
        }
    }

    val currentBrightness by
        screenBrightnessInteractor.gammaBrightness.hydratedStateOf(initialValue)

    /**
     * Whether the device has an ambient light sensor setup for automatic brightness. GraphiumOS:
     * also true when the device has a light sensor, even when the display config doesn't set up
     * automatic brightness (the emulator), so the switch is always there to try.
     */
    val autoBrightnessAvailable: Boolean =
        applicationContext.resources.getBoolean(
            com.android.internal.R.bool.config_automatic_brightness_available
        ) ||
            applicationContext
                .getSystemService(SensorManager::class.java)
                ?.getDefaultSensor(Sensor.TYPE_LIGHT) != null

    private val autoBrightnessFlow: Flow<Boolean> = callbackFlow {
        val resolver = applicationContext.contentResolver
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    trySend(readAutoBrightness())
                }
            }
        resolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        trySend(readAutoBrightness())
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    /** Whether automatic (adaptive) brightness is on for the current user. */
    val autoBrightnessEnabled by autoBrightnessFlow.hydratedStateOf(false)

    private fun readAutoBrightness(): Boolean =
        Settings.System.getIntForUser(
            applicationContext.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            userTracker.userId,
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC

    /** Turns automatic brightness on or off for the current user. */
    suspend fun setAutoBrightness(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            Settings.System.putIntForUser(
                applicationContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                } else {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                },
                userTracker.userId,
            )
        }
    }

    val maxBrightness = screenBrightnessInteractor.maxGammaBrightness
    val minBrightness = screenBrightnessInteractor.minGammaBrightness

    val policyRestriction = brightnessPolicyEnforcementInteractor.brightnessPolicyRestriction

    fun showPolicyRestrictionDialog(restriction: PolicyRestriction.Restricted) {
        brightnessPolicyEnforcementInteractor.startAdminSupportDetailsDialog(restriction)
    }

    val brightnessOverriddenByWindow = screenBrightnessInteractor.brightnessOverriddenByWindow

    val connectedDisplayUnsupported by
        screenBrightnessInteractor.connectedDisplayUnsupported.hydratedStateOf(false)

    fun showToast(viewContext: Context, @StringRes resId: Int) {
        if (brightnessWarningToast.isToastActive()) {
            return
        }
        brightnessWarningToast.show(viewContext, resId)
    }

    fun emitBrightnessTouchForFalsing() {
        falsingInteractor.isFalseTouch(Classifier.BRIGHTNESS_SLIDER)
    }

    suspend fun loadImage(@DrawableRes resId: Int, context: Context): Icon.Loaded? {
        return withTimeoutOrNull(500L) {
            imageLoader
                .loadDrawable(
                    android.graphics.drawable.Icon.createWithResource(context, resId),
                    context = context,
                    maxHeight = 200,
                    maxWidth = 200,
                )
                ?.asIcon(null, resId)
        }
    }

    /**
     * As a brightness slider is dragged, the corresponding events should be sent using this method.
     */
    suspend fun onDrag(drag: Drag) {
        when (drag) {
            is Drag.Dragging -> screenBrightnessInteractor.setTemporaryBrightness(drag.brightness)
            is Drag.Stopped -> screenBrightnessInteractor.setBrightness(drag.brightness)
        }
    }

    fun setIsDragging(dragging: Boolean) {
        if (supportsMirroring) {
            brightnessMirrorShowingInteractorLazy.get().setMirrorShowing(dragging)
        }
    }

    val showMirror by
        if (supportsMirroring) {
                brightnessMirrorShowingInteractorLazy.get().isShowing
            } else {
                MutableStateFlow(false)
            }
            .hydratedStateOf()

    @AssistedFactory
    interface Factory {
        fun create(supportsMirroring: Boolean): BrightnessSliderViewModel
    }

    companion object {
        val initialValue = GammaBrightness(-1)

        @DrawableRes
        fun getIconForPercentage(@FloatRange(0.0, 100.0) percentage: Float): Int {
            return when {
                percentage <= 20f -> R.drawable.ic_brightness_low
                percentage >= 80f -> R.drawable.ic_brightness_full
                else -> R.drawable.ic_brightness_medium
            }
        }
    }
}

fun BrightnessSliderViewModel.Factory.create() = create(supportsMirroring = true)

/** Represents a drag event in a brightness slider. */
sealed interface Drag {
    val brightness: GammaBrightness

    @JvmInline value class Dragging(override val brightness: GammaBrightness) : Drag

    @JvmInline value class Stopped(override val brightness: GammaBrightness) : Drag
}
