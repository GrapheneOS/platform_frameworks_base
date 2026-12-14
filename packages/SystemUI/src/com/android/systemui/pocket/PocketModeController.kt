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

package com.android.systemui.pocket

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.PowerManager
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.statusbar.policy.KeyguardStateController
import javax.inject.Inject

/**
 * Pocket detection. While the screen is on and the proximity sensor is covered, a black layer
 * swallows every touch, so a phone in a pocket or bag cannot be operated by accident. By default
 * it only works on the lock screen; "always" also covers the unlocked phone.
 */
@SysUISingleton
class PocketModeController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val keyguardStateController: KeyguardStateController,
) : CoreStartable, SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val proximity: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    private var listening = false
    private var covered = false
    private var overlay: View? = null

    override fun start() {
        if (proximity == null || sensorManager == null) {
            return
        }
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
        for (name in listOf(Settings.Secure.POCKET_DETECTION, Settings.Secure.POCKET_MODE_ALWAYS)) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(name),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = update()
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
        keyguardStateController.addCallback(
            object : KeyguardStateController.Callback {
                override fun onKeyguardShowingChanged() = refreshOverlay()
            }
        )
        update()
    }

    private fun enabled() = ExtSettings.POCKET_DETECTION.get(context)

    private fun always() = ExtSettings.POCKET_MODE_ALWAYS.get(context)

    /** Starts or stops the sensor: it only runs while the feature is on and the screen is on. */
    private fun update() {
        val shouldListen = enabled() && powerManager?.isInteractive == true
        if (shouldListen && !listening) {
            listening = sensorManager!!.registerListener(
                this, proximity, SensorManager.SENSOR_DELAY_FASTEST, handler)
        } else if (!shouldListen && listening) {
            sensorManager!!.unregisterListener(this)
            handler.removeCallbacks(coverTimeout)
            listening = false
            covered = false
        }
        refreshOverlay()
    }

    /** Turns the cover into pocket mode once it has lasted the chosen delay. */
    private val coverTimeout = Runnable {
        covered = true
        refreshOverlay()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val distance = event.values.firstOrNull() ?: return
        val near = distance < minOf(proximity!!.maximumRange, NEAR_CM)
        handler.removeCallbacks(coverTimeout)
        if (near) {
            // A hand passing over the sensor, for example to pull the shade down, must not
            // blank the screen: only a cover that lasts the delay does.
            val seconds = ExtSettings.POCKET_DELAY.get(context).coerceAtLeast(MIN_DELAY_S)
            handler.postDelayed(coverTimeout, seconds * 1000L)
        } else {
            covered = false
            refreshOverlay()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun refreshOverlay() {
        val show = listening && covered && (always() || keyguardStateController.isShowing)
        if (show && overlay == null) {
            val view = View(context).apply {
                setBackgroundColor(Color.BLACK)
                setOnTouchListener { _, _ -> true }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                title = "PocketMode"
                // Cover the status and navigation bars and the cutout at the same moment as the
                // rest of the screen, with no fade-in.
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                windowAnimations = 0
                privateFlags = privateFlags or
                    WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION
            }
            runCatching { windowManager.addView(view, params) }.onSuccess { overlay = view }
        } else if (!show && overlay != null) {
            runCatching { windowManager.removeView(overlay) }
            overlay = null
        }
    }

    private companion object {
        /** The sensor counts as covered below this distance. */
        const val NEAR_CM = 5f

        /** The shortest delay before pocket mode, in seconds. */
        const val MIN_DELAY_S = 3
    }
}
