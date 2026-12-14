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

package com.android.systemui.batterybar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import javax.inject.Inject

/**
 * Battery bar: a thin line across the top of the screen, above the status bar, as wide as the
 * battery is full. It is green, orange below 20%, red below 10% and blue while charging. The line
 * ignores touches.
 */
@SysUISingleton
class BatteryBarController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
) : CoreStartable {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var bar: BarView? = null

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = apply(intent)
        }

    override fun start() {
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.BATTERY_BAR),
            false,
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            },
            UserHandle.USER_ALL,
        )
        update()
    }

    private fun update() {
        val enabled = ExtSettings.BATTERY_BAR.get(context)
        if (enabled && bar == null) {
            val view = BarView(context)
            val params =
                WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        (BAR_HEIGHT_DP * context.resources.displayMetrics.density).toInt(),
                        WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                        PixelFormat.TRANSLUCENT,
                    )
                    .apply {
                        title = "BatteryBar"
                        gravity = Gravity.TOP or Gravity.START
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
            runCatching { windowManager.addView(view, params) }.onSuccess {
                bar = view
                // The battery broadcast is sticky, so this also delivers the current level.
                context
                    .registerReceiver(
                        receiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        null,
                        handler,
                        Context.RECEIVER_NOT_EXPORTED,
                    )
                    ?.let(::apply)
            }
        } else if (!enabled && bar != null) {
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { windowManager.removeView(bar) }
            bar = null
        }
    }

    private fun apply(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        bar?.set(level * 100 / scale, charging)
    }

    private class BarView(context: Context) : View(context) {
        private val paint = Paint()
        private var percent = 0
        private var charging = false

        fun set(percent: Int, charging: Boolean) {
            this.percent = percent.coerceIn(0, 100)
            this.charging = charging
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            paint.color = Color.argb(60, 128, 128, 128)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.color =
                when {
                    charging -> Color.rgb(66, 133, 244)
                    percent < 10 -> Color.rgb(217, 48, 37)
                    percent < 20 -> Color.rgb(251, 140, 0)
                    else -> Color.rgb(30, 158, 74)
                }
            canvas.drawRect(0f, 0f, width * percent / 100f, height.toFloat(), paint)
        }
    }

    private companion object {
        const val BAR_HEIGHT_DP = 3
    }
}
