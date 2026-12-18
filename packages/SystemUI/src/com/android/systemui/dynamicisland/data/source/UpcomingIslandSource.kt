/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.dynamicisland.data.source

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.ext.settings.UsbPortSecurity
import android.os.Handler
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.res.R
import com.android.systemui.qs.tiles.UsbPortState
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Things that are due or toggled for security: the next alarm, USB-C port mode changes, and the
 * USB-C port auto-revert timer.
 */
@SysUISingleton
class UpcomingIslandSource
@Inject
constructor(private val context: Context, @Main private val mainHandler: Handler) : IslandSource {

    private val alarm = MutableStateFlow<IslandContent?>(null)
    private val usb = MutableStateFlow<IslandContent?>(null)
    private val all = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = all

    // Also true on an emulator, where the port is simulated, so that this can be tested
    private val usbSupported = UsbPortState.isSupported(context)
    private var lastUsbMode: Int =
        if (usbSupported) UsbPortState.read(context) else -1
    private var lastAutoRevertMs: Long =
        if (usbSupported) readAutoRevertMs() else 0L
    private var usbSeq = 0
    private var clearUsbRunnable: Runnable? = null

    private val usbObserver =
        object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                updateUsb(initial = false)
            }
        }

    init {
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = updateAlarm()
            },
            IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
            null,
            mainHandler,
        )
        updateAlarm()
        if (usbSupported) {
            // Apps aren't told about system property changes, so watch the copy of the port
            // mode that the system keeps in settings, and the auto-off time.
            listOf(Settings.Global.USBC_PORT_MODE_MIRROR, Settings.Global.USBC_PORT_AUTO_REVERT)
                .forEach {
                    context.contentResolver.registerContentObserver(
                        Settings.Global.getUriFor(it),
                        false,
                        usbObserver,
                        UserHandle.USER_ALL,
                    )
                }
            // The simulated port of an emulator is not in settings, so also listen to the state
            UsbPortState.addListener { updateUsb(initial = false) }
            UsbPortState.acquire(context)
            updateUsb(initial = true)
        }
    }

    private fun readAutoRevertMs(): Long =
        try {
            UsbPortState.timeout(context).toLong().coerceAtLeast(0L)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read the USB-C turn-off time", e)
            0L
        }

    private fun updateAlarm() {
        val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock
        alarm.value =
            next?.let {
                val dueAt = SystemClock.elapsedRealtime() + (it.triggerTime - System.currentTimeMillis())
                IslandContent(
                    key = "next-alarm",
                    source = IslandSourceType.TIMER_ALARM,
                    priority = IslandPriority.ALARM_OR_TIMER,
                    title = context.getString(R.string.dynamic_island_next_alarm),
                    subtitle = DateFormat.getTimeFormat(context).format(Date(it.triggerTime)),
                    icon = context.getDrawable(R.drawable.ic_island_alarm),
                    chronometerBase = dueAt,
                    countDown = true,
                    dueAt = dueAt,
                    onTap = it.showIntent?.let { intent -> { intent.sendSafely() } },
                )
            }
        publish()
    }

    private fun updateUsb(initial: Boolean) {
        val mode = UsbPortState.read(context)
        val timeoutMs = readAutoRevertMs()
        val modeChanged = mode != lastUsbMode
        val timerChanged = timeoutMs != lastAutoRevertMs

        if (initial) {
            // At boot, only show an ongoing countdown if ports are enabled with an auto-off timer.
            if (mode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED && timeoutMs > 0L) {
                showUsbEnabled(timeoutMs)
            }
            return
        }

        if (!modeChanged && !timerChanged) return
        lastUsbMode = mode
        lastAutoRevertMs = timeoutMs

        when {
            mode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED -> {
                showUsbEnabled(timeoutMs)
            }
            modeChanged -> {
                showUsbModeChanged(mode)
            }
            timerChanged -> {
                showUsbTimerChanged(timeoutMs)
            }
        }
    }

    private fun showUsbEnabled(timeoutMs: Long) {
        cancelClearUsb()
        // The time that the system keeps, when it is there, else the timeout from now
        val now = SystemClock.elapsedRealtime()
        val dueAt =
            when {
                timeoutMs <= 0L -> null
                UsbPortState.revertAt > now -> UsbPortState.revertAt
                else -> now + timeoutMs
            }
        usb.value =
            IslandContent(
                key = "usb-data-${++usbSeq}",
                source = IslandSourceType.CONNECTIVITY,
                priority = IslandPriority.USB_DATA,
                title = context.getString(R.string.dynamic_island_usb_data_on),
                subtitle =
                    if (dueAt != null) {
                        context.getString(R.string.dynamic_island_usb_data_turns_off)
                    } else {
                        context.getString(R.string.dynamic_island_usb_data_on_summary)
                    },
                icon = context.getDrawable(R.drawable.ic_qs_usb),
                accentColor = COLOR_USB_ON,
                animation = IslandAnimation.ShieldPulse,
                chronometerBase = dueAt,
                countDown = dueAt != null,
                dueAt = dueAt,
                transientMs = if (dueAt == null) TRANSIENT_MS else 0L,
            )
        publish()
        if (dueAt == null) scheduleClearUsb()
    }

    private fun showUsbModeChanged(mode: Int) {
        cancelClearUsb()
        val (subtitleRes, color) =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED ->
                    R.string.dynamic_island_usb_mode_off to COLOR_USB_OFF
                UsbPortSecurity.MODE_CHARGING_ONLY ->
                    R.string.dynamic_island_usb_mode_charging_only to COLOR_USB_PROTECTED
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU ->
                    R.string.dynamic_island_usb_mode_charging_locked_afu to COLOR_USB_PROTECTED
                else ->
                    R.string.dynamic_island_usb_mode_charging_locked to COLOR_USB_PROTECTED
            }
        usb.value =
            IslandContent(
                key = "usb-mode-${++usbSeq}",
                source = IslandSourceType.CONNECTIVITY,
                priority = IslandPriority.USB_DATA,
                transientMs = TRANSIENT_MS,
                title = context.getString(R.string.dynamic_island_usb_mode_title),
                subtitle = context.getString(subtitleRes),
                icon = context.getDrawable(R.drawable.ic_qs_usb),
                accentColor = color,
                animation = IslandAnimation.ShieldPulse,
            )
        publish()
        scheduleClearUsb()
    }

    private fun showUsbTimerChanged(timeoutMs: Long) {
        cancelClearUsb()
        val label =
            if (timeoutMs > 0L) DateUtils.formatDuration(timeoutMs).toString()
            else context.getString(R.string.dynamic_island_usb_auto_off_never)
        usb.value =
            IslandContent(
                key = "usb-timer-${++usbSeq}",
                source = IslandSourceType.CONNECTIVITY,
                priority = IslandPriority.USB_DATA,
                transientMs = TRANSIENT_MS,
                title = context.getString(R.string.dynamic_island_usb_auto_off_title),
                subtitle = label,
                shortLabel = label.takeIf { it.length <= 9 },
                icon = context.getDrawable(R.drawable.ic_qs_usb),
                accentColor = COLOR_USB_PROTECTED,
                animation = IslandAnimation.ShieldPulse,
            )
        publish()
        scheduleClearUsb()
    }

    private fun cancelClearUsb() {
        clearUsbRunnable?.let { mainHandler.removeCallbacks(it) }
        clearUsbRunnable = null
    }

    private fun scheduleClearUsb() {
        cancelClearUsb()
        val r = Runnable {
            clearUsbRunnable = null
            usb.value = null
            publish()
        }
        clearUsbRunnable = r
        mainHandler.postDelayed(r, SHOW_MS)
    }

    private fun publish() {
        all.value = listOfNotNull(alarm.value, usb.value)
    }

    private companion object {
        const val TAG = "UpcomingIslandSource"
        const val TRANSIENT_MS = 4_000L
        const val SHOW_MS = 60_000L
        const val COLOR_USB_ON = 0xFF34C759.toInt()
        const val COLOR_USB_PROTECTED = 0xFF5C6BC0.toInt()
        const val COLOR_USB_OFF = 0xFFFF3B30.toInt()
    }
}
