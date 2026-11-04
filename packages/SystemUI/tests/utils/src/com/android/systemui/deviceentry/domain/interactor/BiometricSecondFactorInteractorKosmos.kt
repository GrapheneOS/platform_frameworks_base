package com.android.systemui.deviceentry.domain.interactor

import com.android.internal.widget.lockPatternUtils
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.keyguard.keyguardUpdateMonitor
import com.android.systemui.kosmos.Kosmos
import com.android.systemui.kosmos.Kosmos.Fixture
import com.android.systemui.kosmos.applicationCoroutineScope
import com.android.systemui.kosmos.backgroundCoroutineContext
import com.android.systemui.kosmos.mainCoroutineContext
import com.android.systemui.kosmos.runCurrent
import com.android.systemui.user.domain.interactor.selectedUserInteractor
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

val Kosmos.biometricSecondFactorInteractor by Fixture {
    BiometricSecondFactorInteractor(
        applicationScope = applicationCoroutineScope,
        mainContext = mainCoroutineContext,
        backgroundContext = backgroundCoroutineContext,
        keyguardUpdateMonitor = keyguardUpdateMonitor,
        lockPatternUtils = lockPatternUtils,
        selectedUserInteractor = selectedUserInteractor,
    )
}

/**
 * Reports a fingerprint match of the selected user that needs the biometric second factor PIN, like
 * [com.android.keyguard.KeyguardUpdateMonitor] does. Requires the mock of [keyguardUpdateMonitor].
 */
fun Kosmos.requireBiometricSecondFactor() {
    // Creates the interactor, which registers its callback.
    biometricSecondFactorInteractor
    runCurrent()
    val userId = selectedUserInteractor.getSelectedUserId()
    whenever(keyguardUpdateMonitor.getUserAuthenticatedWithFingerprint(userId)).thenReturn(true)
    argumentCaptor<KeyguardUpdateMonitorCallback>().apply {
        verify(keyguardUpdateMonitor, atLeastOnce()).registerCallback(capture())
        allValues.forEach {
            it.onBiometricSecondFactorRequired(userId, /* isStrongBiometric= */ true)
        }
    }
    runCurrent()
}
