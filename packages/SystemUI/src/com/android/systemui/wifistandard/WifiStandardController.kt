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

package com.android.systemui.wifistandard

import android.content.Context
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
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

/**
 * "Wi-Fi standard indicator" (Graphium > Extra features): a status bar icon with the Wi-Fi
 * generation of the connected network, 4 (802.11n) to 7 (802.11be).
 */
@SysUISingleton
class WifiStandardController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val iconController: StatusBarIconController,
) : CoreStartable {

    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    /** The Wi-Fi generation of each connected Wi-Fi network. */
    private val standards = mutableMapOf<Network, Int>()

    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val info = caps.transportInfo as? WifiInfo
                standards[network] = generation(info?.wifiStandard ?: 0)
                update()
            }

            override fun onLost(network: Network) {
                standards.remove(network)
                update()
            }
        }

    override fun start() {
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.WIFI_STANDARD_INDICATOR),
            false,
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            },
            UserHandle.USER_ALL,
        )
        connectivityManager?.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            callback,
            handler,
        )
        update()
    }

    private fun generation(standard: Int) =
        when (standard) {
            ScanResult.WIFI_STANDARD_11N -> 4
            ScanResult.WIFI_STANDARD_11AC -> 5
            ScanResult.WIFI_STANDARD_11AX -> 6
            ScanResult.WIFI_STANDARD_11BE -> 7
            else -> 0
        }

    private fun update() {
        val generation = standards.values.maxOrNull() ?: 0
        val icon =
            when (generation) {
                4 -> R.drawable.stat_sys_wifi_standard_4
                5 -> R.drawable.stat_sys_wifi_standard_5
                6 -> R.drawable.stat_sys_wifi_standard_6
                7 -> R.drawable.stat_sys_wifi_standard_7
                else -> 0
            }
        if (icon != 0 && ExtSettings.WIFI_STANDARD_INDICATOR.get(context)) {
            iconController.setIcon(
                SLOT,
                icon,
                context.getString(R.string.wifi_standard_description, generation),
            )
        } else {
            iconController.removeIcon(SLOT, 0)
        }
    }

    private companion object {
        const val SLOT = "wifi_standard"
    }
}
