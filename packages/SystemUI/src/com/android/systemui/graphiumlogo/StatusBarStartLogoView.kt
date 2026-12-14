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

package com.android.systemui.graphiumlogo

import android.content.Context
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.android.systemui.plugins.DarkIconDispatcher
import com.android.systemui.res.R

/**
 * The GraphiumOS logo at the start of the status bar, before the clock, shown when "Status bar
 * logo" is on with the position "Left" (Graphium > Extra features). The right-hand position is a
 * regular status icon ([StatusBarLogoController]).
 */
class StatusBarStartLogoView(context: Context) : ImageView(context), DarkIconDispatcher.DarkReceiver {

    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = update()
        }

    init {
        val size = resources.getDimensionPixelSize(R.dimen.status_bar_icon_size_sp)
        layoutParams =
            LinearLayout.LayoutParams(size, size).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                marginEnd = (resources.displayMetrics.density * 6).toInt()
            }
        scaleType = ScaleType.FIT_CENTER
        contentDescription = context.getString(R.string.graphium_logo_description)
        imageTintList = ColorStateList.valueOf(DarkIconDispatcher.DEFAULT_ICON_TINT)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        for (name in
            listOf(
                Settings.Secure.STATUS_BAR_LOGO,
                Settings.Secure.STATUS_BAR_LOGO_STYLE,
                Settings.Secure.STATUS_BAR_LOGO_POSITION,
            )) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(name),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        update()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        super.onDetachedFromWindow()
    }

    private fun update() {
        val show =
            ExtSettings.STATUS_BAR_LOGO.get(context) &&
                ExtSettings.STATUS_BAR_LOGO_POSITION.get(context) == POSITION_LEFT
        visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            setImageResource(
                when (ExtSettings.STATUS_BAR_LOGO_STYLE.get(context)) {
                    1 -> R.drawable.stat_sys_graphium_logo_dot
                    2 -> R.drawable.stat_sys_graphium_logo_square
                    else -> R.drawable.stat_sys_graphium_logo
                }
            )
        }
    }

    override fun onDarkChanged(areas: ArrayList<Rect>, darkIntensity: Float, tint: Int) {
        imageTintList = ColorStateList.valueOf(DarkIconDispatcher.getTint(areas, this, tint))
    }

    companion object {
        const val POSITION_LEFT = 1
    }
}
