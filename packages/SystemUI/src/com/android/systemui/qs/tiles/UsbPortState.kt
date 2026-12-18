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

package com.android.systemui.qs.tiles

import android.content.Context
import android.database.ContentObserver
import android.ext.settings.UsbPortSecurity
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.android.systemui.res.R
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The USB-C port mode as every part of the UI sees it: the tile, the large tile, the dialog.
 *
 * The mode itself is a system property that the system keeps, and that apps cannot observe. The
 * system mirrors it into a global setting for that, which is the source here, so a change made in
 * Settings shows up at once, as does the one of the auto-revert timer.
 *
 * On an emulator there is no USB-C port, and so no system part that changes the mode: it is then
 * changed here, only into the setting, so that the UI can be tested.
 */
object UsbPortState {
    private const val TAG = "UsbPortState"
    private const val NONE = -1
    private const val PENDING_TIMEOUT_MS = 6000L

    /** The mode that is set, [NONE] until the first [refresh]. Read by compose. */
    var mode by mutableIntStateOf(NONE)
        private set

    /** The mode that was asked for and is not set yet, or [NONE]. Read by compose. */
    var pending by mutableIntStateOf(NONE)
        private set

    /** When the timer which turns data off ends, in elapsedRealtime, 0 if none runs. */
    var revertAt by mutableLongStateOf(0)
        private set

    /** A few words for the footer of Quick Settings, after the port was switched by the user. */
    val feedback = MutableSharedFlow<String>(extraBufferCapacity = 1)

    private fun feedbackText(context: Context, mode: Int): String {
        val timeoutMin = timeout(context) / 60_000
        return when {
            mode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED && timeoutMin > 0 ->
                context.getString(R.string.qs_usb_port_feedback_on_timer, timeoutMin)
            else -> context.getString(UsbPortTile.feedbackOf(mode))
        }
    }

    val hasPending: Boolean
        get() = pending != NONE

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Runnable>()
    private val dropPending = Runnable {
        pending = NONE
        notifyListeners()
    }
    private var observer: ContentObserver? = null
    private var users = 0

    // Only for the simulation on an emulator. The settings of the port can only be written by
    // the system and by Settings, so the simulated state is kept here.
    private var simulatedMode = NONE
    private var simulatedRevertAt = 0L
    private var simulatedTimeout = NONE
    private var simulatedTimeoutValue = NONE
    private var simulatedRevert: Runnable? = null

    /** Whether the port can be controlled, and on an emulator whether it can be tested. */
    fun isSupported(context: Context): Boolean =
        context.resources.getBoolean(com.android.internal.R.bool.config_usbPortSecuritySupported) ||
            isSimulated(context)

    private fun isSimulated(context: Context): Boolean =
        Build.IS_EMULATOR &&
            Build.IS_DEBUGGABLE &&
            !context.resources.getBoolean(
                com.android.internal.R.bool.config_usbPortSecuritySupported
            )

    /** The mode that is set now. */
    fun read(context: Context): Int {
        if (simulatedMode != NONE && isSimulated(context)) return simulatedMode
        val mirrored =
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.USBC_PORT_MODE_MIRROR,
                NONE,
            )
        if (mirrored in UsbPortTile.MODES) return mirrored
        return try {
            UsbPortSecurity.MODE_SETTING.get()
        } catch (e: RuntimeException) {
            UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED
        }
    }

    /** Reads the settings again, and tells those who listen. */
    fun refresh(context: Context) {
        val newMode = read(context)
        if (isSimulated(context)) syncSimulatedTimer(context)
        mode = newMode
        revertAt =
            if (isSimulated(context)) {
                simulatedRevertAt
            } else {
                Settings.Global.getLong(
                    context.contentResolver,
                    Settings.Global.USBC_PORT_REVERT_AT,
                    0,
                )
            }
        if (timeoutOverride != NONE && storedTimeout(context) == timeoutOverride) {
            timeoutOverride = NONE
            main.removeCallbacks(dropTimeoutOverride)
        }
        if (pending == newMode) {
            pending = NONE
            main.removeCallbacks(dropPending)
            // The change that was asked for is done: say it in the footer of the panel
            feedback.tryEmit(feedbackText(context, newMode))
        }
        notifyListeners()
    }

    /** What was picked as the timeout, until the setting shows it, so that it is seen at once. */
    var timeoutOverride by mutableIntStateOf(NONE)
        private set

    /** The time after which data is turned off again, 0 for never. */
    fun timeout(context: Context): Int =
        if (timeoutOverride != NONE) timeoutOverride else storedTimeout(context)

    private fun storedTimeout(context: Context): Int =
        if (isSimulated(context) && simulatedTimeoutValue != NONE) simulatedTimeoutValue
        else UsbPortSecurity.AUTO_REVERT_TIMEOUT.get(context)

    /**
     * Saves the timeout at once. It shows as picked without waiting for the setting, and the
     * system starts the timer again with it when data is on.
     */
    fun setTimeout(context: Context, millis: Int) {
        val app = context.applicationContext
        main.post {
            timeoutOverride = millis
            try {
                if (isSimulated(app)) {
                    simulatedTimeoutValue = millis
                } else {
                    UsbPortSecurity.AUTO_REVERT_TIMEOUT.put(app, millis)
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "could not save the timeout $millis", e)
                timeoutOverride = NONE
            }
            main.removeCallbacks(dropTimeoutOverride)
            main.postDelayed(dropTimeoutOverride, PENDING_TIMEOUT_MS)
            refresh(app)
        }
    }

    private val dropTimeoutOverride = Runnable {
        timeoutOverride = NONE
        notifyListeners()
    }

    /** Milliseconds until data is turned off by the timer, 0 if no timer runs. */
    fun millisLeft(): Long {
        if (mode != UsbPortSecurity.MODE_ALL_PORTS_ENABLED || revertAt <= 0) return 0
        return (revertAt - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }

    fun addListener(listener: Runnable) {
        listeners.add(listener)
    }

    fun removeListener(listener: Runnable) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.forEach { it.run() }
    }

    /** Keeps [mode] up to date, for as long as somebody needs it. Call [release] when done. */
    fun acquire(context: Context) {
        val app = context.applicationContext
        main.post {
            if (users++ == 0) {
                val o =
                    object : ContentObserver(main) {
                        override fun onChange(selfChange: Boolean) = refresh(app)
                    }
                observer = o
                listOf(
                        Settings.Global.USBC_PORT_MODE_MIRROR,
                        Settings.Global.USBC_PORT_AUTO_REVERT,
                        Settings.Global.USBC_PORT_REVERT_AT,
                    )
                    .forEach {
                        app.contentResolver.registerContentObserver(
                            Settings.Global.getUriFor(it),
                            false,
                            o,
                            UserHandle.USER_ALL,
                        )
                    }
            }
            refresh(app)
        }
    }

    fun release(context: Context) {
        val app = context.applicationContext
        main.post {
            if (users > 0 && --users == 0) {
                observer?.let { app.contentResolver.unregisterContentObserver(it) }
                observer = null
            }
        }
    }

    /** Asks the system for [newMode]. The mode changes when the system has done it. */
    fun apply(context: Context, newMode: Int) {
        val app = context.applicationContext
        main.post {
            val old = read(app)
            if (newMode == old) return@post
            if (newMode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) protectedMode = old
            pending = newMode
            main.removeCallbacks(dropPending)
            main.postDelayed(dropPending, PENDING_TIMEOUT_MS)
            notifyListeners()
            try {
                if (isSimulated(app)) {
                    simulate(app, newMode)
                } else {
                    app.getSystemService(UsbManager::class.java)?.updatePortSecuritySetting(newMode)
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "could not change the port mode to $newMode", e)
                main.removeCallbacks(dropPending)
                dropPending.run()
            }
        }
    }

    /** What the system part does, as much as the UI can see of it. */
    private fun simulate(context: Context, newMode: Int) {
        simulatedMode = newMode
        simulatedTimeout = timeout(context)
        restartSimulatedTimer(context, simulatedTimeout)
        refresh(context)
    }

    /** The timer which turns data off again, as the system runs it: only while data is on. */
    private fun restartSimulatedTimer(context: Context, timeout: Int) {
        simulatedRevert?.let { main.removeCallbacks(it) }
        simulatedRevert = null
        simulatedRevertAt = 0L
        if (simulatedMode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED && timeout > 0) {
            simulatedRevertAt = SystemClock.elapsedRealtime() + timeout
            val revert = Runnable { simulate(context, protectedMode) }
            simulatedRevert = revert
            main.postDelayed(revert, timeout.toLong())
        }
    }

    /** A new timeout applies at once, like it does in the system: the timer starts again. */
    private fun syncSimulatedTimer(context: Context) {
        val timeout = timeout(context)
        if (simulatedTimeout == NONE) {
            simulatedTimeout = timeout
            return
        }
        if (timeout == simulatedTimeout) return
        simulatedTimeout = timeout
        if (simulatedMode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
            restartSimulatedTimer(context, timeout)
            refresh(context)
        }
    }

    /** The mode that a click on the tile goes to. */
    fun clickTarget(context: Context): Int =
        if (read(context) == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
            protectedMode.takeIf { it != UsbPortSecurity.MODE_ALL_PORTS_ENABLED }
                ?: UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED
        } else {
            UsbPortSecurity.MODE_ALL_PORTS_ENABLED
        }

    /** The mode that was set before data was turned on. */
    var protectedMode = UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED

    /** A change to a mode which exposes the port more than the current one asks for the password. */
    fun opensMore(from: Int, to: Int): Boolean = to > from
}
