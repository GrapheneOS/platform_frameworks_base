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

package com.android.systemui.chargeanim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.ext.settings.ExtSettings
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Handler
import android.os.PowerManager
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import javax.inject.Inject

/**
 * Charging animation: plays when a charger is plugged in while the screen is on. Style, color,
 * length and the rest are chosen in Graphium > Battery. The layer ignores touches.
 */
@SysUISingleton
class ChargingAnimationController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
) : CoreStartable {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private var current: ChargingAnimationView? = null
    private var animator: ValueAnimator? = null

    private val playOnPlug = Runnable {
        val enabled =
            ExtSettings.CHARGING_ANIMATION.get(context, ActivityManager.getCurrentUser())
        // Wireless charging has its own animation.
        if (enabled && powerManager?.isInteractive == true && !isWireless()) {
            play()
        }
    }

    override fun start() {
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    // Wait for the battery state to say what was plugged in.
                    handler.removeCallbacks(playOnPlug)
                    handler.postDelayed(playOnPlug, PLUG_DELAY_MS)
                }
            },
            IntentFilter(Intent.ACTION_POWER_CONNECTED),
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
        // The preview button in Settings. The permission keeps other apps from drawing with it.
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    play()
                }
            },
            IntentFilter(ACTION_PREVIEW),
            android.Manifest.permission.STATUS_BAR_SERVICE,
            handler,
            Context.RECEIVER_EXPORTED,
        )
    }

    private fun isWireless(): Boolean {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ==
            BatteryManager.BATTERY_PLUGGED_WIRELESS
    }

    private fun play() {
        stop()
        val user = ActivityManager.getCurrentUser()
        val level =
            context
                .getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.coerceIn(0, 100) ?: 0
        val view =
            ChargingAnimationView(
                context,
                animationStyle = ExtSettings.CHARGING_ANIMATION_STYLE.get(context, user),
                colorMode = ExtSettings.CHARGING_ANIMATION_COLOR.get(context, user),
                opacity = ExtSettings.CHARGING_ANIMATION_OPACITY.get(context, user) / 100f,
                showPercent = ExtSettings.CHARGING_ANIMATION_PERCENT.get(context, user),
                dim = ExtSettings.CHARGING_ANIMATION_DIM.get(context, user),
                level = level,
            )
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT,
                )
                .apply {
                    title = "ChargingAnimation"
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
        if (runCatching { windowManager.addView(view, params) }.isFailure) {
            return
        }
        current = view
        animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = ExtSettings.CHARGING_ANIMATION_DURATION.get(context, user).toLong()
                interpolator = LinearInterpolator()
                addUpdateListener { view.progress = it.animatedValue as Float }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            remove(view)
                        }
                    }
                )
                start()
            }
    }

    private fun stop() {
        animator?.cancel()
        animator = null
        current?.let { remove(it) }
    }

    private fun remove(view: ChargingAnimationView) {
        if (current !== view) return
        current = null
        runCatching { windowManager.removeView(view) }
    }

    private companion object {
        const val ACTION_PREVIEW = "com.android.systemui.action.PREVIEW_CHARGING_ANIMATION"
        const val PLUG_DELAY_MS = 300L
    }
}
