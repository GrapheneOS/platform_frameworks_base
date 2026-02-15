package com.android.systemui.keyguard.smartspace

import android.app.smartspace.SmartspaceTarget
import android.content.Context
import android.view.LayoutInflater
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.IntentStarter
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventDispatcher
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventNotifier
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceTargetListener
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import com.android.systemui.res.R
import javax.inject.Inject

/**
 * Plugin that provides the lockscreen smartspace view. There's no smartspace service, so there are
 * no smartspace targets. The view only shows the media target, which is set by
 * [LockscreenSmartspaceMediaController].
 */
@SysUISingleton
class LockscreenSmartspaceMediaPlugin @Inject constructor() : BcSmartspaceDataPlugin {
    override fun getView(context: Context): SmartspaceView =
        LayoutInflater.from(context).inflate(R.layout.lockscreen_smartspace_media_view, null)
            as LockscreenSmartspaceMediaView

    override fun registerListener(listener: SmartspaceTargetListener?) {}

    override fun unregisterListener(listener: SmartspaceTargetListener?) {}

    override fun onTargetsAvailable(targets: List<SmartspaceTarget>?) {}

    override fun setEventDispatcher(eventDispatcher: SmartspaceEventDispatcher?) {}

    override fun setIntentStarter(intentStarter: IntentStarter?) {}

    override fun getEventNotifier(): SmartspaceEventNotifier? = null
}
