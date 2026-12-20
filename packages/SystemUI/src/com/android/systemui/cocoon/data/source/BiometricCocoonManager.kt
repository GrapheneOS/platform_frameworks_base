package com.android.systemui.cocoon.data.source

import com.android.keyguard.KeyguardUpdateMonitor
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject

/** Cocoon owns a separate session of the shared event source. */
@SysUISingleton
class BiometricCocoonManager @Inject constructor(keyguardUpdateMonitor: KeyguardUpdateMonitor) :
    com.android.systemui.cocoon.events.data.source.BiometricCocoonManager(
        keyguardUpdateMonitor
    )
