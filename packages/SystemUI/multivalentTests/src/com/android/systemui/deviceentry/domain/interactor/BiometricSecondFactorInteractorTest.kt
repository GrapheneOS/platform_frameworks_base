package com.android.systemui.deviceentry.domain.interactor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED
import com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS
import com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT
import com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_OK
import com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_WRONG
import com.android.internal.widget.LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_LOCKOUT
import com.android.internal.widget.lockPatternUtils
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.keyguard.keyguardUpdateMonitor
import com.android.systemui.SysuiTestCase
import com.android.systemui.authentication.shared.model.AuthenticationResult
import com.android.systemui.deviceentry.shared.model.DeviceUnlockSource
import com.android.systemui.deviceentry.shared.model.DeviceUnlockStatus
import com.android.systemui.kosmos.Kosmos
import com.android.systemui.kosmos.advanceTimeBy
import com.android.systemui.kosmos.collectLastValue
import com.android.systemui.kosmos.collectValues
import com.android.systemui.kosmos.runCurrent
import com.android.systemui.kosmos.runTest
import com.android.systemui.kosmos.testScope
import com.android.systemui.testKosmosNew
import com.android.systemui.user.domain.interactor.selectedUserInteractor
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class BiometricSecondFactorInteractorTest : SysuiTestCase() {
    private val kosmos = testKosmosNew()
    private val underTest by lazy { kosmos.biometricSecondFactorInteractor }
    private val userId by lazy { kosmos.selectedUserInteractor.getSelectedUserId() }

    @Test
    fun secondFactorRequired_isRequired() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            assertThat(isRequired).isFalse()

            requireBiometricSecondFactor()

            assertThat(isRequired).isTrue()
            assertThat(underTest.isPending).isTrue()
        }

    @Test
    fun secondFactorRequired_matchAlreadyDropped_isNotRequired() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)

            // KeyguardUpdateMonitor no longer has the match, e.g. because a callback that ran
            // earlier dropped it.
            keyguardUpdateMonitorCallback().onBiometricSecondFactorRequired(userId, true)

            assertThat(isRequired).isFalse()
        }

    @Test
    fun fingerprintsCleared_isNotRequired() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()

            keyguardUpdateMonitorCallback().onFingerprintsCleared()

            assertThat(isRequired).isFalse()
        }

    @Test
    fun strongAuthRequired_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.isUnlockingWithBiometricAllowed(true)).thenReturn(false)

            keyguardUpdateMonitorCallback().onStrongAuthStateChanged(userId)

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun uiHidden_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()

            underTest.onUiHidden()

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun secondFactorRequired_deviceUnlocked_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            // E.g. the grace period after the screen turned off.
            underTest.onDeviceUnlockStatusChanged(
                DeviceUnlockStatus(true, DeviceUnlockSource.BouncerInput)
            )

            requireBiometricSecondFactor()

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun deviceUnlockStatusChanged_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()

            underTest.onDeviceUnlockStatusChanged(
                DeviceUnlockStatus(true, DeviceUnlockSource.TrustAgent)
            )

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_notRequired_skipped() =
        kosmos.runTest {
            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SKIPPED)

            verify(lockPatternUtils, never()).checkBiometricSecondFactorPin(any(), any())
        }

    @Test
    fun authenticate_correctPin_unlocks() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val unlockRequests by collectValues(underTest.unlockRequests)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)

            assertThat(unlockRequests).hasSize(1)
            underTest.onDeviceUnlockStatusChanged(
                DeviceUnlockStatus(true, DeviceUnlockSource.BiometricSecondFactor)
            )

            // The second factor UI is kept while the bouncer is being dismissed.
            keyguardUpdateMonitorCallback().onFingerprintsCleared()
            assertThat(isRequired).isTrue()
            assertThat(underTest.isPending).isFalse()

            underTest.onUiHidden()
            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognizedWhenKeyguardDone(userId)
            verify(keyguardUpdateMonitor, never()).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_correctPin_lockedAgainBeforeUiHidden_clearsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val unlockRequests by collectValues(underTest.unlockRequests)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)
            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)
            assertThat(unlockRequests).hasSize(1)
            underTest.onDeviceUnlockStatusChanged(
                DeviceUnlockStatus(true, DeviceUnlockSource.BiometricSecondFactor)
            )

            underTest.onDeviceUnlockStatusChanged(DeviceUnlockStatus(false, null))

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_correctPinButDeviceNotUnlocked_revertsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val unlockRequests by collectValues(underTest.unlockRequests)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)
            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)
            assertThat(unlockRequests).hasSize(1)

            // The unlock request got lost, e.g. because DeviceUnlockedInteractor was restarted.
            underTest.onUiHidden()

            assertThat(isRequired).isFalse()
            // Also reverts the unlock reported to TrustManager.
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_matchCantBeCompleted_doesNotUnlock() =
        kosmos.runTest {
            val unlockRequests by collectValues(underTest.unlockRequests)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId))
                .thenReturn(false)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SKIPPED)

            assertThat(unlockRequests).isEmpty()
            assertThat(underTest.isPending).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_unlockRequestNotReceived_revertsFingerprintUnlock() =
        kosmos.runTest {
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)

            // Nothing collects the unlock requests.
            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SKIPPED)

            assertThat(underTest.isPending).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_wrongPin_failsAndStaysRequired() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_WRONG)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.FAILED)

            assertThat(isRequired).isTrue()
            assertThat(underTest.isPending).isTrue()
            verify(keyguardUpdateMonitor, never()).onBiometricSecondFactorVerified(any())
            verify(keyguardUpdateMonitor, never()).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_lockedOut_requiresPrimaryAuth() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val lockouts by collectValues(underTest.onLockedOut)
            requireBiometricSecondFactor()
            val strongAuthTracker = mock<KeyguardUpdateMonitor.StrongAuthTracker>()
            whenever(keyguardUpdateMonitor.strongAuthTracker).thenReturn(strongAuthTracker)
            // For the wrong PIN that starts a lockout, and for attempts during the lockout.
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.FAILED)

            assertThat(isRequired).isFalse()
            assertThat(lockouts).hasSize(1)
            verify(keyguardUpdateMonitor)
                .setUserWaitingForStrongAuthUpdateAfterSecondFactorLockout(userId, true)
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
            // LockSettingsService requires the primary credential by itself.
            verify(lockPatternUtils, never()).requireStrongAuth(any(), any())
        }

    @Test
    fun authenticate_lockedOut_strongAuthAlreadyRequired_doesNotWaitForStrongAuthUpdate() =
        kosmos.runTest {
            val lockouts by collectValues(underTest.onLockedOut)
            requireBiometricSecondFactor()
            val strongAuthTracker = mock<KeyguardUpdateMonitor.StrongAuthTracker>()
            whenever(strongAuthTracker.getStrongAuthForUser(userId))
                .thenReturn(STRONG_AUTH_REQUIRED_AFTER_LOCKOUT)
            whenever(keyguardUpdateMonitor.strongAuthTracker).thenReturn(strongAuthTracker)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.FAILED)

            assertThat(underTest.isPending).isFalse()
            assertThat(lockouts).hasSize(1)
            // KeyguardUpdateMonitor already knows, so no update would end the waiting.
            verify(keyguardUpdateMonitor, never())
                .setUserWaitingForStrongAuthUpdateAfterSecondFactorLockout(any(), any())
        }

    @Test
    fun authenticate_correctPin_withDeviceUnlockedInteractor_unlocksAndKeepsMatchUntilUiHidden() =
        kosmos.runTest {
            // The unlock request is handled before trySend() returns with an unconfined or
            // immediate main dispatcher.
            val deviceUnlockStatus by collectLastValue(deviceUnlockedInteractor.deviceUnlockStatus)
            val isRequired by collectLastValue(underTest.isRequired)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)

            assertThat(deviceUnlockStatus)
                .isEqualTo(DeviceUnlockStatus(true, DeviceUnlockSource.BiometricSecondFactor))
            assertThat(isRequired).isTrue()
            verify(keyguardUpdateMonitor, never()).clearFingerprintRecognized()

            underTest.onUiHidden()

            assertThat(isRequired).isFalse()
            verify(keyguardUpdateMonitor).clearFingerprintRecognizedWhenKeyguardDone(userId)
            verify(keyguardUpdateMonitor, never()).clearFingerprintRecognized()
        }

    @Test
    fun authenticate_matchExpired_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val expiredMatches by collectValues(underTest.onMatchExpired)
            val lockouts by collectValues(underTest.onLockedOut)
            requireBiometricSecondFactor()
            // The PIN was entered too long after the fingerprint match.
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED)

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.FAILED)

            assertThat(isRequired).isFalse()
            assertThat(expiredMatches).hasSize(1)
            assertThat(lockouts).isEmpty()
            // Also lets fingerprint be used again.
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
            verify(keyguardUpdateMonitor, never()).onBiometricSecondFactorVerified(any())
            verify(keyguardUpdateMonitor, never())
                .setUserWaitingForStrongAuthUpdateAfterSecondFactorLockout(any(), any())
        }

    @Test
    fun matchTooOld_dropsMatch() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val expiredMatches by collectValues(underTest.onMatchExpired)
            requireBiometricSecondFactor()

            advanceTimeBy(BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS - 1)
            runCurrent()
            assertThat(isRequired).isTrue()
            assertThat(expiredMatches).isEmpty()

            advanceTimeBy(1)
            runCurrent()
            assertThat(isRequired).isFalse()
            assertThat(expiredMatches).hasSize(1)
            // Also lets fingerprint be used again.
            verify(keyguardUpdateMonitor).clearFingerprintRecognized()
        }

    @Test
    fun matchTooOld_matchCompleted_isNotReported() =
        kosmos.runTest {
            val isRequired by collectLastValue(underTest.isRequired)
            val unlockRequests by collectValues(underTest.unlockRequests)
            val expiredMatches by collectValues(underTest.onMatchExpired)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_OK)
            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)
            assertThat(unlockRequests).hasSize(1)

            advanceTimeBy(BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS)
            runCurrent()

            assertThat(isRequired).isTrue()
            assertThat(expiredMatches).isEmpty()
            verify(keyguardUpdateMonitor, never()).clearFingerprintRecognized()
        }

    @Test
    fun matchTooOld_newerMatch_isKept() =
        kosmos.runTest {
            val expiredMatches by collectValues(underTest.onMatchExpired)
            requireBiometricSecondFactor()
            advanceTimeBy(MATCH_INTERVAL_MS)
            underTest.onUiHidden()
            requireBiometricSecondFactor()

            // The first match would have been too old.
            advanceTimeBy(BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS - MATCH_INTERVAL_MS)
            runCurrent()
            assertThat(underTest.isPending).isTrue()
            assertThat(expiredMatches).isEmpty()

            advanceTimeBy(MATCH_INTERVAL_MS)
            runCurrent()
            assertThat(underTest.isPending).isFalse()
            assertThat(expiredMatches).hasSize(1)
        }

    @Test
    fun authenticate_matchExpired_matchDroppedDuringCheck_isNotReported() =
        kosmos.runTest {
            val expiredMatches by collectValues(underTest.onMatchExpired)
            requireBiometricSecondFactor()
            val callback = keyguardUpdateMonitorCallback()
            whenever(lockPatternUtils.checkBiometricSecondFactorPin(any(), eq(userId))).thenAnswer {
                // While the PIN is being checked, the match is dropped for another reason and
                // followed by a new one.
                underTest.onUiHidden()
                callback.onBiometricSecondFactorRequired(userId, true)
                BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED
            }

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.FAILED)

            // The new match is kept.
            assertThat(underTest.isPending).isTrue()
            assertThat(expiredMatches).isEmpty()
        }

    @Test
    fun authenticate_duringAnotherCheck_waitsForIt() =
        kosmos.runTest {
            val unlockRequests by collectValues(underTest.unlockRequests)
            val expiredMatches by collectValues(underTest.onMatchExpired)
            requireBiometricSecondFactor()
            whenever(keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId)).thenReturn(true)
            var checkCount = 0
            var secondResult: AuthenticationResult? = null
            whenever(lockPatternUtils.checkBiometricSecondFactorPin(any(), eq(userId))).thenAnswer {
                if (checkCount++ == 0) {
                    // The PIN is submitted again while it's being checked.
                    testScope.backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        secondResult = underTest.authenticate(PIN, tryAutoConfirm = false)
                    }
                    BIOMETRIC_SECOND_FACTOR_PIN_OK
                } else {
                    // The first check has completed the fingerprint match.
                    BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED
                }
            }

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = false))
                .isEqualTo(AuthenticationResult.SUCCEEDED)
            runCurrent()

            assertThat(secondResult).isEqualTo(AuthenticationResult.SUCCEEDED)
            assertThat(checkCount).isEqualTo(1)
            assertThat(unlockRequests).hasSize(1)
            assertThat(expiredMatches).isEmpty()
        }

    @Test
    fun authenticate_autoConfirmDisabled_skipped() =
        kosmos.runTest {
            requireBiometricSecondFactor()

            assertThat(underTest.authenticate(PIN, tryAutoConfirm = true))
                .isEqualTo(AuthenticationResult.SKIPPED)

            verify(lockPatternUtils, never()).checkBiometricSecondFactorPin(any(), any())
        }

    @Test
    fun authenticate_autoConfirmEnabled_checksPinOnceComplete() =
        kosmos.runTest {
            whenever(lockPatternUtils.isBiometricSecondFactorEnabled(userId)).thenReturn(true)
            // Only available if auto confirm was enabled when the PIN was set.
            whenever(lockPatternUtils.getBiometricSecondFactorPinLength(userId)).thenReturn(6)
            val isAutoConfirmEnabled by collectLastValue(underTest.isAutoConfirmEnabled)
            val hintedPinLength by collectLastValue(underTest.hintedPinLength)
            requireBiometricSecondFactor()
            stubCheckPin(BIOMETRIC_SECOND_FACTOR_PIN_WRONG)

            assertThat(isAutoConfirmEnabled).isTrue()
            assertThat(hintedPinLength).isEqualTo(6)
            assertThat(underTest.authenticate(listOf(1, 2, 3, 4, 5), tryAutoConfirm = true))
                .isEqualTo(AuthenticationResult.SKIPPED)
            assertThat(underTest.authenticate(listOf(1, 2, 3, 4, 5, 6), tryAutoConfirm = true))
                .isEqualTo(AuthenticationResult.FAILED)
        }

    @Test
    fun pinEnhancedPrivacy_usesSecondFactorSetting() =
        kosmos.runTest {
            whenever(lockPatternUtils.isBiometricSecondFactorEnabled(userId)).thenReturn(true)
            whenever(lockPatternUtils.isBiometricSecondFactorPinEnhancedPrivacyEnabled(userId))
                .thenReturn(false)
            val isPinEnhancedPrivacyEnabled by
                collectLastValue(underTest.isPinEnhancedPrivacyEnabled)

            requireBiometricSecondFactor()

            assertThat(isPinEnhancedPrivacyEnabled).isFalse()
        }

    private fun Kosmos.keyguardUpdateMonitorCallback(): KeyguardUpdateMonitorCallback {
        // Creates the interactor, which registers its callback.
        underTest
        runCurrent()
        return argumentCaptor<KeyguardUpdateMonitorCallback>()
            .apply { verify(keyguardUpdateMonitor, atLeastOnce()).registerCallback(capture()) }
            .lastValue
    }

    private fun Kosmos.stubCheckPin(result: Int) {
        whenever(lockPatternUtils.checkBiometricSecondFactorPin(any(), eq(userId)))
            .thenReturn(result)
    }

    private companion object {
        val PIN = listOf(1, 2, 3, 4)
        const val MATCH_INTERVAL_MS = 5_000L
    }
}
