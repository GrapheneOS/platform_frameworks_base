package com.android.systemui.dynamicbar.data.source

import com.android.keyguard.KeyguardUpdateMonitor
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject

/** DynamicBar owns a separate session of the shared event source. */
@SysUISingleton
class BiometricIslandManager @Inject constructor(keyguardUpdateMonitor: KeyguardUpdateMonitor) :
    com.android.systemui.dynamicbar.events.data.source.BiometricIslandManager(
        keyguardUpdateMonitor
    )
