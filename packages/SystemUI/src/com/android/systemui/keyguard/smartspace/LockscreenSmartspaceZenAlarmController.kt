package com.android.systemui.keyguard.smartspace

import android.app.AlarmManager
import android.app.AlarmManager.AlarmClockInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.os.Handler
import android.text.format.DateFormat
import android.view.View
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.systemui.CoreStartable
import com.android.systemui.broadcast.BroadcastDispatcher
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import com.android.systemui.res.R
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.policy.NextAlarmController
import com.android.systemui.statusbar.policy.NextAlarmController.NextAlarmChangeCallback
import com.android.systemui.statusbar.policy.domain.interactor.ZenModeInteractor
import com.android.systemui.statusbar.policy.domain.model.ZenModeInfo
import com.android.systemui.util.time.SystemClock
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

/**
 * Shows the Do Not Disturb status and the next alarm in the lockscreen date views. The next alarm
 * is shown when it's within [ALARM_VISIBILITY_HOURS], like in KeyguardSliceProvider.
 */
@SysUISingleton
class LockscreenSmartspaceZenAlarmController
@Inject
constructor(
    private val context: Context,
    @Application private val applicationScope: CoroutineScope,
    @Main private val handler: Handler,
    private val alarmManager: AlarmManager,
    private val broadcastDispatcher: BroadcastDispatcher,
    private val systemClock: SystemClock,
    private val nextAlarmController: NextAlarmController,
    private val zenModeInteractor: ZenModeInteractor,
    private val keyguardUpdateMonitor: KeyguardUpdateMonitor,
    private val userTracker: UserTracker,
    private val datePlugin: LockscreenSmartspaceDatePlugin,
) : CoreStartable {
    private val views = mutableSetOf<SmartspaceView>()
    private var mainActiveMode: ZenModeInfo? = null
    private var nextAlarm: AlarmClockInfo? = null
    private val alarmIcon: Drawable? by lazy {
        context.getDrawable(R.drawable.ic_access_alarms_big)
    }

    private val viewAttachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val view = v as SmartspaceView
                views.add(view)
                updateDnd(view)
                updateNextAlarm(view, getNextAlarmText())
            }

            override fun onViewDetachedFromWindow(v: View) {
                views.remove(v as SmartspaceView)
            }
        }

    private val nextAlarmCallback = NextAlarmChangeCallback { alarm ->
        // This can be called on the thread that receives broadcasts.
        handler.post { onNextAlarmChanged(alarm) }
    }

    // Shows the next alarm once it's within the time window.
    private val showNextAlarmListener = AlarmManager.OnAlarmListener { updateNextAlarm() }

    private val keyguardUpdateMonitorCallback =
        object : KeyguardUpdateMonitorCallback() {
            override fun onTimeFormatChanged(timeFormat: String?) {
                updateNextAlarm()
            }

            override fun onTimeZoneChanged(timeZone: TimeZone?) {
                // The next alarm doesn't change, unless the alarm clock sets it again for the new
                // time zone.
                updateNextAlarm()
            }
        }

    override fun start() {
        datePlugin.addOnAttachStateChangeListener(viewAttachListener)
        keyguardUpdateMonitor.registerCallback(keyguardUpdateMonitorCallback)
        nextAlarmController.addCallback(nextAlarmCallback)
        applicationScope.launch {
            zenModeInteractor.mainActiveMode.collect { mode ->
                mainActiveMode = mode
                views.forEach { updateDnd(it) }
            }
        }
        applicationScope.launch {
            // The next alarm doesn't change when the clock is set, but it can then be outside of
            // the time window.
            broadcastDispatcher.broadcastFlow(IntentFilter(Intent.ACTION_TIME_CHANGED)).collect {
                scheduleShowNextAlarm()
            }
        }
    }

    private fun updateDnd(view: SmartspaceView) {
        val mode = mainActiveMode
        if (mode != null) {
            view.setDnd(
                mode.icon.drawable,
                context.getString(R.string.active_mode_content_description, mode.name),
            )
        } else {
            view.setDnd(null, null)
        }
    }

    private fun onNextAlarmChanged(alarm: AlarmClockInfo?) {
        nextAlarm = alarm
        scheduleShowNextAlarm()
    }

    private fun scheduleShowNextAlarm() {
        alarmManager.cancel(showNextAlarmListener)
        val alarm = nextAlarm
        if (alarm != null) {
            val showTime = alarm.triggerTime - TimeUnit.HOURS.toMillis(ALARM_VISIBILITY_HOURS)
            if (showTime > systemClock.currentTimeMillis()) {
                alarmManager.setExact(
                    AlarmManager.RTC,
                    showTime,
                    ALARM_TAG,
                    showNextAlarmListener,
                    handler,
                )
            }
        }
        updateNextAlarm()
    }

    private fun updateNextAlarm() {
        val text = getNextAlarmText()
        // The date and weather area is placed below the small clock when there's a next alarm.
        zenModeInteractor.setHasNextAlarm(text != null)
        views.forEach { updateNextAlarm(it, text) }
    }

    private fun updateNextAlarm(view: SmartspaceView, text: String?) {
        if (text != null) {
            view.setNextAlarm(alarmIcon, text)
        } else {
            view.setNextAlarm(null, null)
        }
    }

    /** Returns the time of the next alarm if it should be shown. */
    private fun getNextAlarmText(): String? {
        val alarm = nextAlarm ?: return null
        val limit =
            systemClock.currentTimeMillis() + TimeUnit.HOURS.toMillis(ALARM_VISIBILITY_HOURS)
        if (alarm.triggerTime > limit) {
            return null
        }
        val pattern =
            if (DateFormat.is24HourFormat(context, userTracker.userId)) "HH:mm" else "h:mm"
        return DateFormat.format(pattern, alarm.triggerTime).toString()
    }

    private companion object {
        const val ALARM_TAG = "lock_screen_next_alarm"
        const val ALARM_VISIBILITY_HOURS = 12L
    }
}
