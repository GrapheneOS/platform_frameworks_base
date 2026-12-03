package com.android.systemui.keyguard.smartspace

import android.app.AlarmManager
import android.app.AlarmManager.AlarmClockInfo
import android.content.Intent
import android.os.Handler
import android.testing.TestableLooper
import android.testing.TestableLooper.RunWithLooper
import android.text.format.DateFormat
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.settingslib.notification.modes.TestModeBuilder.MANUAL_DND
import com.android.systemui.SysuiTestCase
import com.android.systemui.kosmos.applicationCoroutineScope
import com.android.systemui.kosmos.runCurrent
import com.android.systemui.kosmos.runTest
import com.android.systemui.kosmos.useUnconfinedTestDispatcher
import com.android.systemui.res.R
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.policy.NextAlarmController
import com.android.systemui.statusbar.policy.NextAlarmController.NextAlarmChangeCallback
import com.android.systemui.statusbar.policy.data.repository.fakeZenModeRepository
import com.android.systemui.statusbar.policy.domain.interactor.zenModeInteractor
import com.android.systemui.testKosmos
import com.android.systemui.util.time.FakeSystemClock
import com.google.common.truth.Truth.assertThat
import java.util.SimpleTimeZone
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
@RunWithLooper(setAsMainLooper = true)
class LockscreenSmartspaceZenAlarmControllerTest : SysuiTestCase() {
    private val kosmos = testKosmos().useUnconfinedTestDispatcher()
    private val clock = FakeSystemClock()
    private val alarmManager = mock<AlarmManager>()
    private val nextAlarmController = mock<NextAlarmController>()
    private val keyguardUpdateMonitor = mock<KeyguardUpdateMonitor>()
    private val userTracker = mock<UserTracker>()
    private val datePlugin = mock<LockscreenSmartspaceDatePlugin>()
    private val view = mock<LockscreenSmartspaceDateView>()

    private lateinit var testableLooper: TestableLooper
    private lateinit var viewAttachListener: View.OnAttachStateChangeListener
    private lateinit var nextAlarmCallback: NextAlarmChangeCallback
    private lateinit var keyguardUpdateMonitorCallback: KeyguardUpdateMonitorCallback
    private var is24HourFormat = false

    @Before
    fun setUp() {
        testableLooper = TestableLooper.get(this)
        whenever(userTracker.userId).thenReturn(context.userId)
        // This uses the resources of the context, which are a Mockito spy, so it can't be done
        // while the arguments of a verification are being matched.
        is24HourFormat = DateFormat.is24HourFormat(context, context.userId)

        LockscreenSmartspaceZenAlarmController(
                context,
                kosmos.applicationCoroutineScope,
                Handler(testableLooper.looper),
                alarmManager,
                fakeBroadcastDispatcher,
                clock,
                nextAlarmController,
                kosmos.zenModeInteractor,
                keyguardUpdateMonitor,
                userTracker,
                datePlugin,
            )
            .start()

        viewAttachListener =
            argumentCaptor<View.OnAttachStateChangeListener>().run {
                verify(datePlugin).addOnAttachStateChangeListener(capture())
                firstValue
            }
        nextAlarmCallback =
            argumentCaptor<NextAlarmChangeCallback>().run {
                verify(nextAlarmController).addCallback(capture())
                firstValue
            }
        keyguardUpdateMonitorCallback =
            argumentCaptor<KeyguardUpdateMonitorCallback>().run {
                verify(keyguardUpdateMonitor).registerCallback(capture())
                firstValue
            }

        viewAttachListener.onViewAttachedToWindow(view)
        clearInvocations(view)
    }

    @Test
    fun nextAlarmWithinTimeWindow_isShown() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1)

        setNextAlarm(triggerTime)

        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isTrue()
    }

    @Test
    fun nextAlarmAfterTimeWindow_isShownOnceItsWithinTimeWindow() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(13)

        setNextAlarm(triggerTime)

        verify(view).setNextAlarm(null, null)
        verify(view, never()).setNextAlarm(any(), any())
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isFalse()

        val listener =
            argumentCaptor<AlarmManager.OnAlarmListener>().run {
                verify(alarmManager)
                    .setExact(
                        eq(AlarmManager.RTC),
                        eq(triggerTime - TimeUnit.HOURS.toMillis(12)),
                        any(),
                        capture(),
                        any(),
                    )
                firstValue
            }
        clock.advanceTime(TimeUnit.HOURS.toMillis(1))
        listener.onAlarm()

        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isTrue()
    }

    @Test
    fun clockSetBack_nextAlarmAfterTimeWindow_isHiddenUntilItsWithinTimeWindow() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(11)
        setNextAlarm(triggerTime)
        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        verify(alarmManager, never()).setExact(any(), any(), any(), any(), any())
        clearInvocations(view)

        setClock(clock.currentTimeMillis() - TimeUnit.HOURS.toMillis(2))

        verify(view).setNextAlarm(null, null)
        verify(view, never()).setNextAlarm(any(), any())
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isFalse()

        val listener =
            argumentCaptor<AlarmManager.OnAlarmListener>().run {
                verify(alarmManager)
                    .setExact(
                        eq(AlarmManager.RTC),
                        eq(triggerTime - TimeUnit.HOURS.toMillis(12)),
                        any(),
                        capture(),
                        any(),
                    )
                firstValue
            }
        clock.advanceTime(TimeUnit.HOURS.toMillis(1))
        listener.onAlarm()

        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isTrue()
    }

    @Test
    fun clockSetForward_nextAlarmWithinTimeWindow_isShown() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(13)
        setNextAlarm(triggerTime)
        clearInvocations(view, alarmManager)

        setClock(clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(2))

        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isTrue()
        verify(alarmManager, never()).setExact(any(), any(), any(), any(), any())
    }

    @Test
    fun nextAlarmRemoved_isHidden() {
        setNextAlarm(clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1))
        clearInvocations(view)

        nextAlarmCallback.onNextAlarmChanged(null)
        testableLooper.processAllMessages()

        verify(view).setNextAlarm(null, null)
        assertThat(kosmos.zenModeInteractor.hasNextAlarm.value).isFalse()
    }

    @Test
    fun viewAttached_showsNextAlarm() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1)
        setNextAlarm(triggerTime)
        val otherView = mock<LockscreenSmartspaceDateView>()

        viewAttachListener.onViewAttachedToWindow(otherView)

        verify(otherView).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
    }

    @Test
    fun viewDetached_isNotUpdated() {
        viewAttachListener.onViewDetachedFromWindow(view)

        setNextAlarm(clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1))

        verify(view, never()).setNextAlarm(anyOrNull(), anyOrNull())
    }

    @Test
    fun timeFormatChanged_updatesNextAlarm() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1)
        setNextAlarm(triggerTime)
        clearInvocations(view)

        keyguardUpdateMonitorCallback.onTimeFormatChanged("24")

        verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
    }

    @Test
    fun timeZoneChanged_updatesNextAlarm() {
        val triggerTime = clock.currentTimeMillis() + TimeUnit.HOURS.toMillis(1)
        setNextAlarm(triggerTime)
        val previousAlarm = formatAlarm(triggerTime)
        clearInvocations(view)

        val previousTimeZone = TimeZone.getDefault()
        val timeZone =
            SimpleTimeZone(
                previousTimeZone.getOffset(triggerTime) + TimeUnit.MINUTES.toMillis(30).toInt(),
                "test",
            )
        try {
            TimeZone.setDefault(timeZone)
            keyguardUpdateMonitorCallback.onTimeZoneChanged(timeZone)

            assertThat(formatAlarm(triggerTime)).isNotEqualTo(previousAlarm)
            verify(view).setNextAlarm(any(), eq(formatAlarm(triggerTime)))
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }

    @Test
    fun dndActive_isShown() =
        kosmos.runTest {
            val description =
                context.getString(R.string.active_mode_content_description, MANUAL_DND.name)

            fakeZenModeRepository.activateMode(MANUAL_DND.id)
            runCurrent()

            verify(view).setDnd(any(), eq(description))

            fakeZenModeRepository.deactivateMode(MANUAL_DND.id)
            runCurrent()

            verify(view).setDnd(null, null)
        }

    private fun setNextAlarm(triggerTime: Long) {
        nextAlarmCallback.onNextAlarmChanged(AlarmClockInfo(triggerTime, null))
        testableLooper.processAllMessages()
    }

    private fun setClock(timeMillis: Long) {
        clock.setCurrentTimeMillis(timeMillis)
        fakeBroadcastDispatcher.sendIntentToMatchingReceiversOnly(
            context,
            Intent(Intent.ACTION_TIME_CHANGED),
        )
        kosmos.runCurrent()
    }

    private fun formatAlarm(triggerTime: Long): String {
        val pattern = if (is24HourFormat) "HH:mm" else "h:mm"
        return DateFormat.format(pattern, triggerTime).toString()
    }
}
