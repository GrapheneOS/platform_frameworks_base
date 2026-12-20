package com.android.systemui.dynamicbar.data.source

import android.content.Context
import com.android.systemui.statusbar.NotificationListener
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

/** DynamicBar owns a separate session of the shared event source. */
@SysUISingleton
class NotificationIslandManager @Inject constructor(
    notificationListener: NotificationListener,
    @Application context: Context,
    @Application applicationScope: CoroutineScope,
) :
    com.android.systemui.dynamicbar.events.data.source.NotificationIslandManager(
        notificationListener, context, applicationScope
    )
