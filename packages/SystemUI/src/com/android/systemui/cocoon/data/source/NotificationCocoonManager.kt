package com.android.systemui.cocoon.data.source

import android.content.Context
import com.android.systemui.statusbar.NotificationListener
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

/** Cocoon owns a separate session of the shared event source. */
@SysUISingleton
class NotificationCocoonManager @Inject constructor(
    notificationListener: NotificationListener,
    @Application context: Context,
    @Application applicationScope: CoroutineScope,
) :
    com.android.systemui.cocoon.events.data.source.NotificationCocoonManager(
        notificationListener, context, applicationScope
    )
