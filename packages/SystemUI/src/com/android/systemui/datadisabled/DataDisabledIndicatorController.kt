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

package com.android.systemui.datadisabled

import android.content.Context
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.os.Handler
import android.os.HandlerExecutor
import android.os.UserHandle
import android.provider.Settings
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.res.R
import com.android.systemui.statusbar.phone.ui.StatusBarIconController
import javax.inject.Inject

/**
 * Data-disabled indicator: while the switch is on, a SIM card is ready, airplane mode is off and
 * mobile data is turned off, a small icon among the status bar icons says so.
 */
@SysUISingleton
class DataDisabledIndicatorController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val iconController: StatusBarIconController,
) : CoreStartable {

    private val baseTelephony = context.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager = context.getSystemService(SubscriptionManager::class.java)
    private val executor = HandlerExecutor(handler)

    /** The SIM that carries mobile data, and the listener registered on it. */
    private var telephony: TelephonyManager? = null
    private var listenedSubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
    private var dataEnabled = true

    private val callback =
        object :
            TelephonyCallback(),
            TelephonyCallback.DataEnabledListener,
            TelephonyCallback.ServiceStateListener {
            override fun onDataEnabledChanged(enabled: Boolean, reason: Int) {
                dataEnabled = enabled
                update()
            }

            override fun onServiceStateChanged(state: ServiceState) {
                // The SIM state can change with the service state.
                update()
            }
        }

    override fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
        listOf(
                Settings.Secure.getUriFor(Settings.Secure.DATA_DISABLED_INDICATOR),
                Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON),
            )
            .forEach {
                context.contentResolver.registerContentObserver(
                    it,
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
            }
        // The data SIM can change, or appear after boot.
        subscriptionManager?.addOnSubscriptionsChangedListener(
            executor,
            object : SubscriptionManager.OnSubscriptionsChangedListener() {
                override fun onSubscriptionsChanged() = listen()
            },
        )
        listen()
    }

    /** Moves the telephony listener to the current data SIM. */
    private fun listen() {
        val subId = SubscriptionManager.getDefaultDataSubscriptionId()
        if (subId == listenedSubId) {
            update()
            return
        }
        telephony?.unregisterTelephonyCallback(callback)
        telephony = null
        listenedSubId = subId
        if (SubscriptionManager.isValidSubscriptionId(subId)) {
            telephony = baseTelephony?.createForSubscriptionId(subId)
            dataEnabled = telephony?.isDataEnabled ?: true
            runCatching { telephony?.registerTelephonyCallback(executor, callback) }
        }
        update()
    }

    private fun update() {
        val airplane =
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        val show =
            ExtSettings.DATA_DISABLED_INDICATOR.get(context) &&
                telephony != null &&
                telephony?.simState == TelephonyManager.SIM_STATE_READY &&
                !dataEnabled &&
                !airplane
        if (show) {
            iconController.setIcon(
                SLOT,
                R.drawable.stat_sys_data_disabled,
                context.getString(R.string.data_disabled_description),
            )
        } else {
            iconController.removeIcon(SLOT, 0)
        }
    }

    private companion object {
        const val SLOT = "data_disabled"
    }
}
