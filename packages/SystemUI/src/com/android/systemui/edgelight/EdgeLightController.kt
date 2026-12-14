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

package com.android.systemui.edgelight

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.ext.settings.ExtSettings
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.Handler
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.statusbar.notification.collection.NotifPipeline
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.collection.notifcollection.NotifCollectionListener
import javax.inject.Inject

/**
 * Edge light: when a new notification arrives while the screen is on, the edges of the screen
 * glow for a moment in the color of the notification. Ongoing, silent and group summary
 * notifications do not trigger it. The layer ignores touches.
 */
@SysUISingleton
class EdgeLightController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val notifPipeline: NotifPipeline,
) : CoreStartable {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private var current: EdgeView? = null

    override fun start() {
        notifPipeline.addCollectionListener(
            object : NotifCollectionListener {
                override fun onEntryAdded(entry: NotificationEntry) {
                    handler.post { onNotification(entry) }
                }
            }
        )
    }

    private fun onNotification(entry: NotificationEntry) {
        if (!ExtSettings.EDGE_LIGHT.get(context) || powerManager?.isInteractive != true) {
            return
        }
        val notification = entry.sbn.notification
        val skipped = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY
        if (notification.flags and skipped != 0 ||
            entry.importance < NotificationManager.IMPORTANCE_DEFAULT) {
            return
        }
        show(notification.color.takeIf { it != Notification.COLOR_DEFAULT } ?: Color.WHITE)
    }

    private fun show(color: Int) {
        current?.let { runCatching { windowManager.removeView(it) } }
        val view = EdgeView(context, color).apply { alpha = 0f }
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
                    title = "EdgeLight"
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
        if (runCatching { windowManager.addView(view, params) }.isFailure) {
            return
        }
        current = view
        view.animate().alpha(1f).setDuration(FADE_IN_MS).withEndAction {
            view.animate().alpha(0f).setDuration(FADE_OUT_MS).withEndAction {
                runCatching { windowManager.removeView(view) }
                if (current === view) current = null
            }
        }
    }

    /** Four gradients that start at the screen edges and fade towards the middle. */
    private class EdgeView(context: Context, private val color: Int) : View(context) {
        private val paint = Paint()
        private val thickness = EDGE_DP * context.resources.displayMetrics.density

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val clear = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
            val strong = Color.argb(230, Color.red(color), Color.green(color), Color.blue(color))
            fun gradient(x0: Float, y0: Float, x1: Float, y1: Float) =
                LinearGradient(x0, y0, x1, y1, strong, clear, Shader.TileMode.CLAMP)
            paint.shader = gradient(0f, 0f, 0f, thickness)
            canvas.drawRect(0f, 0f, w, thickness, paint)
            paint.shader = gradient(0f, h, 0f, h - thickness)
            canvas.drawRect(0f, h - thickness, w, h, paint)
            paint.shader = gradient(0f, 0f, thickness, 0f)
            canvas.drawRect(0f, 0f, thickness, h, paint)
            paint.shader = gradient(w, 0f, w - thickness, 0f)
            canvas.drawRect(w - thickness, 0f, w, h, paint)
        }
    }

    private companion object {
        const val EDGE_DP = 28
        const val FADE_IN_MS = 300L
        const val FADE_OUT_MS = 1400L
    }
}
