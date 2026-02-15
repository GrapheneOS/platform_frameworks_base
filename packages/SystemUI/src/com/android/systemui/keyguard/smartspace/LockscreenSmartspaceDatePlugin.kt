package com.android.systemui.keyguard.smartspace

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.VisibleForTesting
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.IntentStarter
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventDispatcher
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventNotifier
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import com.android.systemui.res.R
import com.android.systemui.shared.R as sharedR
import javax.inject.Inject

/**
 * Plugin that provides the lockscreen date views. [LockscreenSmartspaceZenAlarmController] shows
 * the Do Not Disturb status and the next alarm in them.
 */
@SysUISingleton
class LockscreenSmartspaceDatePlugin @Inject constructor() : BcSmartspaceDataPlugin {
    private val attachedViews = mutableSetOf<View>()
    private val attachListeners = mutableSetOf<View.OnAttachStateChangeListener>()

    @VisibleForTesting
    val viewAttachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                attachedViews.add(v)
                attachListeners.toList().forEach { it.onViewAttachedToWindow(v) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                attachedViews.remove(v)
                attachListeners.toList().forEach { it.onViewDetachedFromWindow(v) }
            }
        }

    override fun getView(context: Context): SmartspaceView =
        createView(context, sharedR.id.date_smartspace_view)

    override fun getLargeClockView(context: Context): SmartspaceView =
        createView(context, sharedR.id.date_smartspace_view_large)

    private fun createView(context: Context, id: Int): SmartspaceView {
        val view =
            LayoutInflater.from(context).inflate(R.layout.lockscreen_smartspace_date_view, null)
                as LockscreenSmartspaceDateView
        // The lockscreen preview finds the date views by their IDs.
        view.id = id
        view.addOnAttachStateChangeListener(viewAttachListener)
        return view
    }

    /** Notifies the listener when a date view is attached or detached, including attached ones. */
    override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
        attachListeners.add(listener)
        attachedViews.toList().forEach { listener.onViewAttachedToWindow(it) }
    }

    override fun setEventDispatcher(eventDispatcher: SmartspaceEventDispatcher?) {}

    override fun setIntentStarter(intentStarter: IntentStarter?) {}

    override fun getEventNotifier(): SmartspaceEventNotifier? = null
}
