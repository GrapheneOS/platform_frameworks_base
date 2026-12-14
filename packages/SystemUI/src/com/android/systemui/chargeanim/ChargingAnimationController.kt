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

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.ext.settings.ExtSettings
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import javax.inject.Inject
import kotlin.math.hypot

/**
 * Charging animation: when a charger is plugged in while the screen is on, a ripple spreads from
 * the bottom of the screen and fades out. The layer ignores touches.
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
    private var current: RippleView? = null

    override fun start() {
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (ExtSettings.CHARGING_ANIMATION.get(context) &&
                        powerManager?.isInteractive == true) {
                        play()
                    }
                }
            },
            IntentFilter(Intent.ACTION_POWER_CONNECTED),
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun play() {
        current?.let { runCatching { windowManager.removeView(it) } }
        val view = RippleView(context)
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
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            addUpdateListener { view.progress = it.animatedValue as Float }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        runCatching { windowManager.removeView(view) }
                        if (current === view) current = null
                    }
                }
            )
            start()
        }
    }

    private class RippleView(context: Context) : View(context) {
        private val paint =
            Paint().apply {
                style = Paint.Style.STROKE
                isAntiAlias = true
                strokeWidth = STROKE_DP * context.resources.displayMetrics.density
            }

        var progress = 0f
            set(value) {
                field = value
                invalidate()
            }

        override fun onDraw(canvas: Canvas) {
            val reach = hypot(width.toFloat(), height.toFloat())
            paint.color = Color.argb(((1f - progress) * 200).toInt(), 120, 230, 150)
            canvas.drawCircle(width / 2f, height.toFloat(), reach * progress, paint)
        }
    }

    private companion object {
        const val DURATION_MS = 1100L
        const val STROKE_DP = 6
    }
}
