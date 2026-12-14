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

package com.android.systemui.smartpixels

import android.content.Context
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import javax.inject.Inject

/**
 * Smart Pixels, for OLED screens: a layer on top of everything that turns one pixel in four off,
 * or every second pixel with the stronger pattern. Fewer lit pixels wear the panel less, and the
 * pattern moves every minute so that no pixel stays off for long. The layer ignores touches.
 */
@SysUISingleton
class SmartPixelsController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
) : CoreStartable {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var view: PatternView? = null

    private val shift =
        object : Runnable {
            override fun run() {
                view?.shiftPattern()
                handler.postDelayed(this, SHIFT_INTERVAL_MS)
            }
        }

    override fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
        for (name in listOf(Settings.Secure.SMART_PIXELS, Settings.Secure.SMART_PIXELS_STRONG)) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(name),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        update()
    }

    private fun update() {
        val enabled = ExtSettings.SMART_PIXELS.get(context)
        val strong = ExtSettings.SMART_PIXELS_STRONG.get(context)
        // A change of strength replaces the layer; the pattern is fixed when it is created.
        if (view != null && (!enabled || view?.strong != strong)) {
            handler.removeCallbacks(shift)
            runCatching { windowManager.removeView(view) }
            view = null
        }
        if (enabled && view == null) {
            val pattern = PatternView(context, strong)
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
                        title = "SmartPixels"
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
            runCatching { windowManager.addView(pattern, params) }.onSuccess {
                view = pattern
                handler.postDelayed(shift, SHIFT_INTERVAL_MS)
            }
        }
    }

    /**
     * Draws a repeating 2x2 tile with one black pixel (a checkerboard of two when [strong]), moved
     * one step at a time.
     */
    private class PatternView(context: Context, val strong: Boolean) : View(context) {
        private val paint =
            Paint().apply {
                isFilterBitmap = false
                shader =
                    BitmapShader(
                        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.TRANSPARENT)
                            setPixel(0, 0, Color.BLACK)
                            if (strong) setPixel(1, 1, Color.BLACK)
                        },
                        Shader.TileMode.REPEAT,
                        Shader.TileMode.REPEAT,
                    )
            }
        private var phase = 0

        fun shiftPattern() {
            phase = (phase + 1) % 4
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.translate((phase and 1).toFloat(), (phase shr 1).toFloat())
            canvas.drawRect(-2f, -2f, width + 2f, height + 2f, paint)
            canvas.restore()
        }
    }

    private companion object {
        const val SHIFT_INTERVAL_MS = 60_000L
    }
}
