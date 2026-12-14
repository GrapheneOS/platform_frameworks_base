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
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.res.R
import com.android.systemui.statusbar.phone.ui.StatusBarIconController
import javax.inject.Inject

/** Shows a small GraphiumOS logo among the status bar icons while the switch is on. */
@SysUISingleton
class StatusBarLogoController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val iconController: StatusBarIconController,
) : CoreStartable {

    override fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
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

    private fun update() {
        // The left-hand position is drawn by StatusBarStartLogoView instead.
        if (ExtSettings.STATUS_BAR_LOGO.get(context) &&
            ExtSettings.STATUS_BAR_LOGO_POSITION.get(context) !=
                StatusBarStartLogoView.POSITION_LEFT) {
            iconController.setIcon(
                SLOT,
                when (ExtSettings.STATUS_BAR_LOGO_STYLE.get(context)) {
                    1 -> R.drawable.stat_sys_graphium_logo_dot
                    2 -> R.drawable.stat_sys_graphium_logo_square
                    else -> R.drawable.stat_sys_graphium_logo
                },
                context.getString(R.string.graphium_logo_description),
            )
        } else {
            iconController.removeIcon(SLOT, 0)
        }
    }

    private companion object {
        const val SLOT = "graphium_logo"
    }
}
