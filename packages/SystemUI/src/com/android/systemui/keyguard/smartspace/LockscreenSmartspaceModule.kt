package com.android.systemui.keyguard.smartspace

import com.android.systemui.CoreStartable
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.DATE_SMARTSPACE_DATA_PLUGIN
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Named

/**
 * Shows the date, the Do Not Disturb status, the next alarm and the playing media on the lockscreen
 * with the smartspace plugins. This is how SystemUIGoogle does it, without using a smartspace
 * service.
 */
@Module
interface LockscreenSmartspaceModule {
    @Binds
    fun bindSmartspaceDataPlugin(plugin: LockscreenSmartspaceMediaPlugin): BcSmartspaceDataPlugin

    @Binds
    @Named(DATE_SMARTSPACE_DATA_PLUGIN)
    fun bindDateSmartspaceDataPlugin(plugin: LockscreenSmartspaceDatePlugin): BcSmartspaceDataPlugin

    @Binds
    @IntoMap
    @ClassKey(LockscreenSmartspaceZenAlarmController::class)
    fun bindZenAlarmController(controller: LockscreenSmartspaceZenAlarmController): CoreStartable

    @Binds
    @IntoMap
    @ClassKey(LockscreenSmartspaceMediaController::class)
    fun bindMediaController(controller: LockscreenSmartspaceMediaController): CoreStartable
}
