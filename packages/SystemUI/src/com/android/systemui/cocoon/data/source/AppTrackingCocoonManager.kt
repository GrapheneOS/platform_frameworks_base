package com.android.systemui.cocoon.data.source

import android.content.Context
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import javax.inject.Inject

/** Cocoon owns a separate session of the shared event source. */
@SysUISingleton
class AppTrackingCocoonManager @Inject constructor(@Application context: Context) :
    com.android.systemui.cocoon.events.data.source.AppTrackingCocoonManager(
        context
    )
