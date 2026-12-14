/*
 * Copyright (C) 2023 The Android Open Source Project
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
package com.android.systemui.deviceentry.domain.interactor

import android.content.Context
import android.ext.settings.ExtSettings
import android.provider.Settings.System.LOCKSCREEN_SOUNDS_ENABLED
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.keyguard.logging.BiometricUnlockLogger
import com.android.systemui.Flags
import com.android.systemui.biometrics.data.repository.FingerprintPropertyRepository
import com.android.systemui.biometrics.shared.model.FingerprintSensorType
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dump.DumpManager
import com.android.systemui.keyevent.domain.interactor.KeyEventInteractor
import com.android.systemui.keyguard.data.repository.BiometricSettingsRepository
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.power.shared.model.WakeSleepReason
import com.android.systemui.user.domain.interactor.SelectedUserInteractor
import com.android.systemui.util.kotlin.FlowDumperImpl
import com.android.systemui.util.kotlin.sample
import com.android.systemui.util.settings.SystemSettings
import com.android.systemui.util.time.SystemClock
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart

/**
 * Business logic for device entry haptic events. Determines whether the haptic should play. In
 * particular, there are extra guards for whether device entry error and successes haptics should
 * play when the physical fingerprint sensor is located on the power button.
 */
@SysUISingleton
class DeviceEntryHapticsInteractor
@Inject
constructor(
    @Application private val context: Context,
    biometricSettingsRepository: BiometricSettingsRepository,
    deviceEntryBiometricAuthInteractor: DeviceEntryBiometricAuthInteractor,
    deviceEntryFingerprintAuthInteractor: DeviceEntryFingerprintAuthInteractor,
    deviceEntrySourceInteractor: DeviceEntrySourceInteractor,
    fingerprintPropertyRepository: FingerprintPropertyRepository,
    keyEventInteractor: KeyEventInteractor,
    private val logger: BiometricUnlockLogger,
    powerInteractor: PowerInteractor,
    keyguardInteractor: KeyguardInteractor,
    keyguardUpdateMonitor: KeyguardUpdateMonitor,
    private val systemClock: SystemClock,
    dumpManager: DumpManager,
    private val systemSettings: SystemSettings,
    private val selectedUserInteractor: SelectedUserInteractor,
) : FlowDumperImpl(dumpManager) {
    private val powerButtonSideFpsEnrolled =
        combineTransform(
                fingerprintPropertyRepository.sensorType,
                biometricSettingsRepository.isFingerprintEnrolledAndEnabled,
            ) { sensorType, enrolledAndEnabled ->
                if (sensorType == FingerprintSensorType.POWER_BUTTON) {
                    emit(enrolledAndEnabled)
                } else {
                    emit(false)
                }
            }
            .distinctUntilChanged()
    private val powerButtonDown: Flow<Boolean> = keyEventInteractor.isPowerButtonDown
    private val lastPowerButtonWakeup: Flow<Long> =
        powerInteractor.detailedWakefulness
            .filter { it.isAwakeFrom(WakeSleepReason.POWER_BUTTON) }
            .map { systemClock.uptimeMillis() }
            .onStart {
                // If the power button hasn't been pressed, we still want this to evaluate to true:
                // `uptimeMillis() - lastPowerButtonWakeup > recentPowerButtonPressThresholdMs`
                emit(recentPowerButtonPressThresholdMs * -1L - 1L)
            }

    /** Emits when a fingerprint matched for a user with a biometric second factor. */
    private val biometricSecondFactorRequired: Flow<Unit> = callbackFlow {
        val callback =
            object : KeyguardUpdateMonitorCallback() {
                override fun onBiometricSecondFactorRequired(
                    userId: Int,
                    isStrongBiometric: Boolean,
                ) {
                    trySend(Unit)
                }
            }
        keyguardUpdateMonitor.registerCallback(callback)
        awaitClose { keyguardUpdateMonitor.removeCallback(callback) }
    }

    private val playSuccessHapticOnDeviceEntryFromBiometricSource: Flow<Unit> =
        filterSuccessHaptic(deviceEntrySourceInteractor.deviceEntryFromBiometricSource)

    val playSuccessHapticOnBiometricSecondFactorRequired: Flow<Unit> =
        filterSuccessHaptic(biometricSecondFactorRequired)
            .dumpWhileCollecting("playSuccessHapticOnBiometricSecondFactorRequired")

    private fun filterSuccessHaptic(events: Flow<*>): Flow<Unit> =
        events
            .sample(
                combine(
                    powerButtonSideFpsEnrolled,
                    powerButtonDown,
                    lastPowerButtonWakeup,
                    ::Triple,
                )
            )
            .filter { (sideFpsEnrolled, powerButtonDown, lastPowerButtonWakeup) ->
                val sideFpsAllowsHaptic =
                    !powerButtonDown &&
                        systemClock.uptimeMillis() - lastPowerButtonWakeup >
                            recentPowerButtonPressThresholdMs
                val allowHaptic = !sideFpsEnrolled || sideFpsAllowsHaptic
                if (!allowHaptic) {
                    logger.d("Skip success haptic. Recent power button press or button is down.")
                }
                allowHaptic
            }
            // map to Unit
            .map {}

    private val playSuccessHapticOnDeviceEntryFromDeviceEntryIcon: Flow<Unit> =
        deviceEntrySourceInteractor.attemptEnterDeviceFromDeviceEntryIcon
            .map { keyguardInteractor.isKeyguardDismissible.value }
            .filter { it } // only play if the keyguard is dismissible
            // map to Unit
            .map {}

    /**
     * Indicates when success haptics should play when the device is entered. When entering via a
     * biometric sources, this always occurs on successful fingerprint authentications. It also
     * occurs on successful face authentication but only if the lockscreen is bypassed.
     */
    val playSuccessHapticOnDeviceEntry: Flow<Unit> =
        (if (Flags.msdlFeedback()) {
            merge(
                    playSuccessHapticOnDeviceEntryFromBiometricSource,
                    playSuccessHapticOnDeviceEntryFromDeviceEntryIcon,
                )
                .dumpWhileCollecting("playSuccessHaptic")
        } else {
            playSuccessHapticOnDeviceEntryFromBiometricSource.dumpWhileCollecting(
                "playSuccessHaptic"
            )
        })
            // "Vibrate on fingerprint success" (Graphium > Extra features).
            .filter { ExtSettings.FINGERPRINT_SUCCESS_VIBRATION.get(context) }

    private val playErrorHapticForBiometricFailure: Flow<Unit> =
        merge(
                deviceEntryFingerprintAuthInteractor.fingerprintFailure,
                deviceEntryBiometricAuthInteractor.faceOnlyFaceFailure,
            )
            // map to Unit
            .map {}
            .dumpWhileCollecting("playErrorHapticForBiometricFailure")

    val playErrorHaptic: Flow<Unit> =
        playErrorHapticForBiometricFailure
            .sample(combine(powerButtonSideFpsEnrolled, powerButtonDown, ::Pair))
            .filter { (sideFpsEnrolled, powerButtonDown) ->
                val allowHaptic = !sideFpsEnrolled || !powerButtonDown
                if (!allowHaptic) {
                    logger.d("Skip error haptic. Power button is down.")
                }
                allowHaptic
            }
            // "Vibrate on fingerprint error" (Graphium > Extra features).
            .filter { ExtSettings.FINGERPRINT_ERROR_VIBRATION.get(context) }
            // map to Unit
            .map {}
            .dumpWhileCollecting("playErrorHaptic")

    private val recentPowerButtonPressThresholdMs = 400L

    fun isEntrySoundEnabled(): Boolean =
        systemSettings.getIntForUser(
            LOCKSCREEN_SOUNDS_ENABLED,
            1,
            selectedUserInteractor.getSelectedUserId(),
        ) == 1
}
