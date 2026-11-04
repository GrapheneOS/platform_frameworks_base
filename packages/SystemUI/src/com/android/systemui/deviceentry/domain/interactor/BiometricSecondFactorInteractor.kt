package com.android.systemui.deviceentry.domain.interactor

import android.util.Log
import androidx.annotation.MainThread
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_LOCKOUT
import com.android.internal.widget.LockscreenCredential
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitor.BSF_TAG
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.systemui.authentication.shared.model.AuthenticationResult
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.deviceentry.shared.model.DeviceUnlockSource
import com.android.systemui.deviceentry.shared.model.DeviceUnlockStatus
import com.android.systemui.user.domain.interactor.SelectedUserInteractor
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@SysUISingleton
class BiometricSecondFactorInteractor
@Inject
constructor(
    @Application private val applicationScope: CoroutineScope,
    @Main private val mainContext: CoroutineContext,
    @Background private val backgroundContext: CoroutineContext,
    private val keyguardUpdateMonitor: KeyguardUpdateMonitor,
    private val lockPatternUtils: LockPatternUtils,
    private val selectedUserInteractor: SelectedUserInteractor,
) {
    private sealed class State(val userId: Int)

    /**
     * A fingerprint match that waits for the second factor PIN. Compared by identity, so that a PIN
     * that was entered for one match can't complete another one.
     */
    private class Pending(userId: Int, val isStrongBiometric: Boolean) : State(userId)

    /**
     * The match was completed and an unlock was requested, which [DeviceUnlockedInteractor] hasn't
     * confirmed yet (see [onDeviceUnlockStatusChanged]). The completed match is reverted if the
     * device doesn't get unlocked with it.
     */
    private class Verified(userId: Int) : State(userId)

    /**
     * The device was unlocked with the completed match. The bouncer keeps showing the second factor
     * UI until it's hidden.
     */
    private class Unlocked(userId: Int) : State(userId)

    private val state = MutableStateFlow<State?>(null)

    /** The last unlock status reported by [DeviceUnlockedInteractor]. */
    private var isDeviceUnlocked = false

    /** Whether the bouncer has to ask the selected user for the second factor PIN. */
    val isRequired: StateFlow<Boolean> =
        combine(state, selectedUserInteractor.selectedUser) { currentState, userId ->
                currentState?.userId == userId
            }
            .stateIn(applicationScope, SharingStarted.Eagerly, initialValue = false)

    /** Whether a fingerprint match is waiting for the second factor PIN. */
    val isPending: Boolean
        get() = state.value is Pending

    private data class PinSettings(
        val userId: Int,
        /** Only available if auto confirm was enabled when the PIN was set. */
        val pinLength: Int = LockPatternUtils.PIN_LENGTH_UNAVAILABLE,
        val isPinEnhancedPrivacyEnabled: Boolean = true,
    ) {
        val isAutoConfirmEnabled: Boolean
            get() = pinLength >= LockPatternUtils.MIN_AUTO_PIN_REQUIREMENT_LENGTH
    }

    private val pinSettings =
        MutableStateFlow(PinSettings(selectedUserInteractor.getSelectedUserId()))

    /** Whether the auto confirm feature is enabled for the second factor PIN. */
    val isAutoConfirmEnabled: StateFlow<Boolean> =
        pinSettings
            .map { it.isAutoConfirmEnabled }
            .stateIn(applicationScope, SharingStarted.Eagerly, initialValue = false)

    /** The length of the second factor PIN to show a hint for, or `null` to not show a hint. */
    val hintedPinLength: StateFlow<Int?> =
        pinSettings
            .map { settings -> settings.pinLength.takeIf { it == HINTED_PIN_LENGTH } }
            .stateIn(applicationScope, SharingStarted.Eagerly, initialValue = null)

    /** Whether the "enhanced PIN privacy" setting is enabled for the second factor PIN. */
    val isPinEnhancedPrivacyEnabled: StateFlow<Boolean> =
        pinSettings
            .map { it.isPinEnhancedPrivacyEnabled }
            .stateIn(applicationScope, SharingStarted.Eagerly, initialValue = true)

    private val _onLockedOut = MutableSharedFlow<Unit>()

    /**
     * Emits when the second factor PIN gets locked out. The pending fingerprint match is dropped in
     * that case, and the primary credential is required.
     */
    val onLockedOut: SharedFlow<Unit> = _onLockedOut.asSharedFlow()

    private val _onMatchExpired = MutableSharedFlow<Unit>()

    /**
     * Emits when the fingerprint match is dropped because it's too old to be completed, i.e. the
     * second factor PIN wasn't entered in time. The fingerprint has to be used again before the
     * PIN.
     */
    val onMatchExpired: SharedFlow<Unit> = _onMatchExpired.asSharedFlow()

    /**
     * Serializes the PIN checks. A check that's started while another one is in progress, e.g.
     * because the PIN was submitted twice, would otherwise find that the other one has completed
     * the match and handle it as expired.
     */
    private val authenticationMutex = Mutex()

    /**
     * Requests to unlock the device after the second factor PIN was verified. A rendezvous channel
     * is used so that a request is never delivered after the fact, e.g. to a collector that only
     * starts after the device has been locked again.
     */
    private val unlockRequestChannel = Channel<Unit>()

    /** Emits each time the device has to be unlocked because the second factor was verified. */
    val unlockRequests: Flow<Unit> = unlockRequestChannel.receiveAsFlow()

    private val keyguardUpdateMonitorCallback =
        object : KeyguardUpdateMonitorCallback() {
            override fun onBiometricSecondFactorRequired(userId: Int, isStrongBiometric: Boolean) {
                // Callbacks that ran before this one may have dropped the match already.
                if (!keyguardUpdateMonitor.getUserAuthenticatedWithFingerprint(userId)) {
                    return
                }
                if (isDeviceUnlocked) {
                    // E.g. during the grace period after the screen turned off, where the device
                    // is entered without asking for authentication. The match mustn't stay
                    // around for a later lock.
                    Log.d(BSF_TAG, "dropping fingerprint match: device is unlocked")
                    keyguardUpdateMonitor.clearFingerprintRecognized()
                    return
                }
                Log.d(BSF_TAG, "second factor required, userId: $userId")
                val pending = Pending(userId, isStrongBiometric)
                state.value = pending
                expireLater(pending)
            }

            override fun onFingerprintsCleared() {
                // A completed match is cleared once the device has been unlocked with it. Keeping
                // its state until the second factor UI is hidden avoids switching the bouncer back
                // to the primary authentication method while it's being dismissed.
                if (state.value is Pending) {
                    Log.d(BSF_TAG, "fingerprint match dropped")
                    state.value = null
                }
            }

            override fun onStrongAuthStateChanged(userId: Int) {
                val pending = state.value as? Pending ?: return
                if (
                    pending.userId == userId &&
                        !keyguardUpdateMonitor.isUnlockingWithBiometricAllowed(
                            pending.isStrongBiometric
                        )
                ) {
                    drop("strong auth required")
                }
            }
        }

    init {
        applicationScope.launch {
            withContext(mainContext) {
                keyguardUpdateMonitor.registerCallback(keyguardUpdateMonitorCallback)
            }
        }
        applicationScope.launch {
            // Refreshed for each fingerprint match, so that changed settings are taken into
            // account.
            merge(
                    selectedUserInteractor.selectedUser.map {},
                    state.filterIsInstance<Pending>().map {},
                )
                .collectLatest {
                    val userId = selectedUserInteractor.getSelectedUserId()
                    pinSettings.value = withContext(backgroundContext) { loadPinSettings(userId) }
                }
        }
    }

    /** Whether the selected user has a biometric second factor. Cached by [LockPatternUtils]. */
    fun isEnabled(): Boolean =
        lockPatternUtils.isBiometricSecondFactorEnabled(selectedUserInteractor.getSelectedUserId())

    /**
     * Attempts to verify the second factor PIN of the pending fingerprint match, and to unlock the
     * device with that match.
     *
     * @param input The digits of the PIN.
     * @param tryAutoConfirm `true` if called while the user inputs the PIN, without an explicit
     *   request to verify it.
     * @return [AuthenticationResult.SKIPPED] if there's no fingerprint match or the input isn't
     *   ready to be auto-confirmed.
     */
    suspend fun authenticate(input: List<Any>, tryAutoConfirm: Boolean): AuthenticationResult =
        authenticationMutex.withLock { authenticateLocked(input, tryAutoConfirm) }

    private suspend fun authenticateLocked(
        input: List<Any>,
        tryAutoConfirm: Boolean,
    ): AuthenticationResult {
        val current = state.value
        if (
            input.isEmpty() ||
                current == null ||
                current.userId != selectedUserInteractor.getSelectedUserId()
        ) {
            return AuthenticationResult.SKIPPED
        }
        // The match may have been completed by a check that this one had to wait for.
        val pending = current as? Pending ?: return AuthenticationResult.SUCCEEDED
        val userId = pending.userId

        if (tryAutoConfirm) {
            val settings = pinSettings.value
            if (
                settings.userId != userId ||
                    !settings.isAutoConfirmEnabled ||
                    input.size < settings.pinLength
            ) {
                return AuthenticationResult.SKIPPED
            }
        }

        val credential = LockscreenCredential.createPin(input.joinToString(""))
        val result =
            try {
                withContext(backgroundContext) {
                    lockPatternUtils.checkBiometricSecondFactorPin(credential, userId)
                }
            } finally {
                credential.zeroize()
            }

        when (result) {
            LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_OK -> return onPinVerified(pending)
            // Also the result of an attempt that wasn't checked because of a lockout, e.g. while
            // Gatekeeper still reports a timeout after unlocking with the primary credential.
            LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT -> handleLockout(userId)
            LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED -> handleMatchExpired(pending)
            else -> Log.d(BSF_TAG, "wrong second factor PIN, userId: $userId")
        }
        return AuthenticationResult.FAILED
    }

    /**
     * Drops the fingerprint match once LockSettingsService no longer completes it, rather than only
     * when a PIN is entered for it after that. This also lets the fingerprint be used again.
     */
    private fun expireLater(pending: Pending) {
        applicationScope.launch {
            delay(LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS)
            // A PIN check that's in progress may still complete the match.
            authenticationMutex.withLock { handleMatchExpired(pending) }
        }
    }

    /**
     * Drops the fingerprint match, which is too old to be completed. Nothing is reported if the
     * match was dropped in the meantime, e.g. while the PIN was being checked, which happens for
     * another reason. A newer match isn't affected.
     */
    private suspend fun handleMatchExpired(pending: Pending) {
        val isExpired =
            withContext(mainContext) {
                if (state.value === pending) {
                    drop("fingerprint match expired")
                    true
                } else {
                    false
                }
            }
        if (isExpired) {
            _onMatchExpired.emit(Unit)
        }
    }

    /**
     * Drops the pending fingerprint match after a lockout of the second factor PIN, for which
     * LockSettingsService requires the primary credential.
     */
    private suspend fun handleLockout(userId: Int) {
        withContext(mainContext) {
            // KeyguardUpdateMonitor learns about the primary credential being required
            // asynchronously. Fingerprint mustn't be used in the meantime.
            val strongAuthFlags =
                keyguardUpdateMonitor.strongAuthTracker.getStrongAuthForUser(userId)
            if ((strongAuthFlags and STRONG_AUTH_REQUIRED_AFTER_LOCKOUT) == 0) {
                keyguardUpdateMonitor.setUserWaitingForStrongAuthUpdateAfterSecondFactorLockout(
                    userId,
                    true,
                )
            }
            drop("second factor PIN locked out")
        }
        _onLockedOut.emit(Unit)
    }

    private suspend fun onPinVerified(pending: Pending): AuthenticationResult {
        val userId = pending.userId
        val isUnlocking =
            withContext(mainContext) {
                when {
                    state.value !== pending -> {
                        Log.d(BSF_TAG, "fingerprint match was dropped, userId: $userId")
                        false
                    }
                    !keyguardUpdateMonitor.onBiometricSecondFactorVerified(userId) -> {
                        drop("fingerprint match couldn't be completed")
                        false
                    }
                    else -> {
                        Log.d(BSF_TAG, "second factor verified, userId: $userId")
                        // Set before requesting the unlock, which may already be handled before
                        // trySend() returns (see onDeviceUnlockStatusChanged).
                        state.value = Verified(userId)
                        if (unlockRequestChannel.trySend(Unit).isFailure) {
                            // Also reverts the unlock that was reported to TrustManager.
                            drop("unlock request wasn't received")
                            false
                        } else {
                            true
                        }
                    }
                }
            }
        if (!isUnlocking) {
            return AuthenticationResult.SKIPPED
        }
        // Erases the PIN from memory like AuthenticationInteractor does for the primary credential.
        // The delay avoids making the bouncer dismiss animation janky.
        applicationScope.launch(backgroundContext) {
            delay(5.seconds)
            System.gc()
            System.runFinalization()
            System.gc()
        }
        return AuthenticationResult.SUCCEEDED
    }

    /**
     * Notifies that the second factor UI has been hidden. A pending fingerprint match is dropped,
     * so that the bouncer asks for the primary authentication method the next time it's shown.
     */
    @MainThread
    fun onUiHidden() {
        val current = state.value
        if (current is Unlocked) {
            state.value = null
            // The device was entered with the match. Like KeyguardViewMediator does when the
            // keyguard is done, this lets fingerprint be used again and TrustManager forget the
            // match, without locking the unlocked user again.
            keyguardUpdateMonitor.clearFingerprintRecognizedWhenKeyguardDone(current.userId)
        } else {
            drop("second factor UI hidden")
        }
    }

    /**
     * Notifies about the device unlock status, each time it changes. A fingerprint match only
     * applies to the lock state that it was made in, so a pending match is dropped. A completed
     * match is reverted unless the device was unlocked with it.
     */
    @MainThread
    fun onDeviceUnlockStatusChanged(status: DeviceUnlockStatus) {
        isDeviceUnlocked = status.isUnlocked
        when (val current = state.value) {
            is Verified ->
                if (
                    status.isUnlocked &&
                        status.deviceUnlockSource == DeviceUnlockSource.BiometricSecondFactor
                ) {
                    state.value = Unlocked(current.userId)
                } else {
                    drop("device wasn't unlocked with the second factor")
                }
            is Unlocked ->
                if (!status.isUnlocked) {
                    state.value = null
                    keyguardUpdateMonitor.clearFingerprintRecognized()
                }
            else -> drop("device unlock status changed")
        }
    }

    /** Drops the pending or completed fingerprint match, if any. */
    @MainThread
    private fun drop(reason: String) {
        val current = state.value
        if (current is Pending || current is Verified) {
            Log.d(BSF_TAG, "dropping fingerprint match: $reason")
            state.value = null
            // Also drops the pending auth token of the match, and reverts a fingerprint unlock
            // that was reported to TrustManager.
            keyguardUpdateMonitor.clearFingerprintRecognized()
        }
    }

    private fun loadPinSettings(userId: Int): PinSettings {
        if (!lockPatternUtils.isBiometricSecondFactorEnabled(userId)) {
            return PinSettings(userId)
        }
        return PinSettings(
            userId = userId,
            pinLength = lockPatternUtils.getBiometricSecondFactorPinLength(userId),
            isPinEnhancedPrivacyEnabled =
                lockPatternUtils.isBiometricSecondFactorPinEnhancedPrivacyEnabled(userId),
        )
    }

    private companion object {
        /** Same as AuthenticationRepository.hintedPinLength of the primary PIN. */
        const val HINTED_PIN_LENGTH = 6
    }
}
