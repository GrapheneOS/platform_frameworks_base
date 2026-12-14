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

package com.android.systemui.dynamicisland.data.source

import android.content.Context
import android.ext.settings.ExtSettings
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandActionStyle
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.res.R
import com.android.systemui.statusbar.policy.BluetoothController
import com.android.systemui.statusbar.policy.HotspotController
import com.android.systemui.statusbar.policy.SecurityController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Connections: hotspot, VPN, Bluetooth and Wi-Fi events, each shown briefly when turned on or
 * connected (and again for hotspot when its connected device count changes).
 */
@SysUISingleton
class ConnectivityIslandSource
@Inject
constructor(
    private val context: Context,
    hotspotController: HotspotController,
    securityController: SecurityController,
    bluetoothController: BluetoothController,
    @Application private val scope: CoroutineScope,
) : IslandSource {

    private val hotspot = MutableStateFlow<IslandContent?>(null)
    private val vpn = MutableStateFlow<IslandContent?>(null)
    private val bluetooth = MutableStateFlow<IslandContent?>(null)
    private val wifi = MutableStateFlow<IslandContent?>(null)
    private var wifiJob: Job? = null
    // The Wi-Fi network shown last; the one that is up when SystemUI starts counts as shown
    private var wifiNetwork: Network? = null
    private var lastWifiSsid: String? = null
    private var wifiSeq = 0
    @Volatile private var lastWifiLostAtMs = 0L
    @Volatile private var lastWifiChangeAtMs = 0L
    @Volatile private var lastHotspotChangeAtMs = 0L
    private var hotspotDisabledAtMs = 0L
    private var devicesBeforeDisable = 0

    private val all = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = all

    private var hotspotJob: Job? = null
    private var vpnJob: Job? = null
    private var bluetoothJob: Job? = null
    private var hotspotWasOn = hotspotController.isHotspotEnabled
    private var lastHotspotDevices = hotspotController.numConnectedDevices
    private var hotspotSeq = 0
    private var vpnWasOn = securityController.isVpnEnabled
    private var lastBluetoothDevice: String? = null
    private var lastBluetoothBattery: Int = -1
    private var bluetoothSeq = 0

    init {
        val wifiManager = context.getSystemService(WifiManager::class.java)

        hotspotController.addCallback(
            object : HotspotController.Callback {
                override fun onHotspotChanged(enabled: Boolean, numDevices: Int) {
                    val now = SystemClock.elapsedRealtime()
                    when {
                        !enabled -> {
                            hotspotJob?.cancel()
                            hotspot.value = null
                            if (hotspotWasOn) {
                                hotspotDisabledAtMs = now
                                devicesBeforeDisable = lastHotspotDevices
                                lastHotspotChangeAtMs = now
                            }
                            lastHotspotDevices = 0
                        }
                        !hotspotController.isHotspotEnabled -> {
                            // Ignore stale/transient callback if SoftAP is not actually enabled.
                            return
                        }
                        !hotspotWasOn &&
                            hotspotDisabledAtMs > 0L &&
                            (now - hotspotDisabledAtMs) < SOFTAP_RESTART_BLIP_MS &&
                            (now - lastWifiChangeAtMs) < WIFI_COOLDOWN_MS &&
                            numDevices == devicesBeforeDisable -> {
                            // STA+AP channel-switch restart triggered by Wi-Fi; don't emit a fake
                            // Hotspot popup.
                            lastHotspotDevices = numDevices
                        }
                        (!hotspotWasOn || numDevices != lastHotspotDevices) &&
                            ExtSettings.DYNAMIC_ISLAND_HOTSPOT.get(context) -> {
                            if (!hotspotWasOn) {
                                lastHotspotChangeAtMs = now
                            }
                            lastHotspotDevices = numDevices
                            hotspot.value =
                                IslandContent(
                                    key = "hotspot-${++hotspotSeq}",
                                    source = IslandSourceType.CONNECTIVITY,
                                    priority = IslandPriority.HOTSPOT,
                                    transientMs = 4_000L,
                                    title = context.getString(R.string.dynamic_island_hotspot),
                                    subtitle =
                                        context.resources.getQuantityString(
                                            R.plurals.dynamic_island_hotspot_devices,
                                            numDevices,
                                            numDevices,
                                        ),
                                    shortLabel = if (numDevices > 0) "$numDevices" else null,
                                    icon = context.getDrawable(R.drawable.ic_hotspot),
                                    accentColor = COLOR_HOTSPOT,
                                    animation = IslandAnimation.SignalWave,
                                    actions =
                                        listOf(
                                            IslandAction(
                                                context.getString(R.string.dynamic_island_hotspot_turn_off),
                                                null,
                                                IslandActionStyle.Neutral,
                                            ) {
                                                hotspotController.setHotspotEnabled(false)
                                            }
                                        ),
                                )
                            showHotspot()
                        }
                        else -> lastHotspotDevices = numDevices
                    }
                    hotspotWasOn = enabled
                    publish()
                }
            }
        )

        securityController.addCallback(
            object : SecurityController.SecurityControllerCallback {
                override fun onStateChanged() {
                    val on = securityController.isVpnEnabled
                    if (on && !vpnWasOn && ExtSettings.DYNAMIC_ISLAND_VPN.get(context)) {
                        val name = securityController.primaryVpnName
                        vpn.value =
                            IslandContent(
                                key = "vpn",
                                source = IslandSourceType.CONNECTIVITY,
                                priority = IslandPriority.CONNECTION,
                                transientMs = 4_000L,
                                title = context.getString(R.string.dynamic_island_vpn),
                                subtitle = name ?: context.getString(R.string.dynamic_island_vpn_connected),
                                icon = context.getDrawable(R.drawable.stat_sys_vpn_ic),
                                accentColor = COLOR_VPN,
                                animation = IslandAnimation.ShieldPulse,
                            )
                        showFor(true)
                    } else if (!on) {
                        vpnJob?.cancel()
                        vpn.value = null
                    }
                    vpnWasOn = on
                    publish()
                }
            }
        )

        bluetoothController.addCallback(
            object : BluetoothController.Callback {
                override fun onBluetoothStateChange(enabled: Boolean) {}

                override fun onBluetoothDevicesChanged() {
                    val connected = bluetoothController.connectedDevices.firstOrNull()
                    val device = connected?.name ?: bluetoothController.connectedDeviceName
                    val battery = connected?.minBatteryLevelWithMemberDevices ?: -1
                    when {
                        // A device has just connected
                        device != null &&
                            device != lastBluetoothDevice &&
                            ExtSettings.DYNAMIC_ISLAND_BLUETOOTH.get(context) -> {
                            bluetooth.value =
                                bluetoothContent(device, battery, "bluetooth-${++bluetoothSeq}")
                            showFor(false)
                        }
                        // Battery level reported or changed on an already-connected device
                        device != null &&
                            device == lastBluetoothDevice &&
                            battery >= 0 &&
                            battery != lastBluetoothBattery &&
                            ExtSettings.DYNAMIC_ISLAND_BLUETOOTH.get(context) -> {
                            val existing = bluetooth.value
                            if (existing != null) {
                                // Still visible: update in place smoothly
                                bluetooth.value = bluetoothContent(device, battery, existing.key)
                            } else {
                                // Pop up briefly to show the updated Bluetooth battery level
                                bluetooth.value =
                                    bluetoothContent(device, battery, "bluetooth-${++bluetoothSeq}")
                                showFor(false)
                            }
                        }
                        device == null -> {
                            bluetoothJob?.cancel()
                            bluetooth.value = null
                            lastBluetoothBattery = -1
                        }
                    }
                    lastBluetoothDevice = device
                    if (device != null && battery >= 0) {
                        lastBluetoothBattery = battery
                    }
                    publish()
                }
            }
        )

        // Wi-Fi: a real STA internet network that has just connected
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        // The network that is already up (at boot) does not pop up
        val initialActive = connectivity?.activeNetwork
        val initialCaps = initialActive?.let { connectivity.getNetworkCapabilities(it) }
        if (initialActive != null && isRealWifiNetwork(initialCaps)) {
            wifiNetwork = initialActive
            lastWifiSsid = extractSsid(initialCaps) ?: extractSsidFromManager(wifiManager)
        }
        connectivity?.registerNetworkCallback(
            NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build(),
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (!isRealWifiNetwork(caps)) return
                    if (wifiManager != null && !wifiManager.isWifiEnabled) return
                    val ssid = extractSsid(caps) ?: extractSsidFromManager(wifiManager)
                    scope.launch {
                        val now = SystemClock.elapsedRealtime()
                        if (network == wifiNetwork) {
                            // If real SSID arrived on a follow-up callback while pill is active,
                            // update the title in place without re-triggering.
                            if (ssid != null && ssid != lastWifiSsid) {
                                lastWifiSsid = ssid
                                wifi.value?.let { cur ->
                                    wifi.value = cur.copy(title = ssid)
                                    publish()
                                }
                            }
                            return@launch
                        }
                        val isCollateralHotspotBlip =
                            (now - lastHotspotChangeAtMs) < HOTSPOT_COOLDOWN_MS
                        val isSameSsidBlip =
                            ssid != null &&
                                ssid == lastWifiSsid &&
                                (now - lastWifiLostAtMs) < WIFI_RECONNECT_BLIP_MS
                        wifiNetwork = network
                        if (ssid != null) lastWifiSsid = ssid
                        lastWifiChangeAtMs = now
                        if (isCollateralHotspotBlip || isSameSsidBlip) return@launch
                        if (!ExtSettings.DYNAMIC_ISLAND_WIFI.get(context)) return@launch
                        wifi.value =
                            IslandContent(
                                key = "wifi-${++wifiSeq}",
                                source = IslandSourceType.CONNECTIVITY,
                                priority = IslandPriority.CONNECTION,
                                transientMs = 4_000L,
                                title = ssid ?: context.getString(R.string.dynamic_island_wifi),
                                subtitle = context.getString(R.string.dynamic_island_wifi_connected),
                                icon = context.getDrawable(com.android.internal.R.drawable.ic_wifi_signal_4),
                                accentColor = COLOR_WIFI,
                                animation = IslandAnimation.SignalWave,
                            )
                        showWifi()
                        publish()
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch {
                        if (network != wifiNetwork) return@launch
                        val now = SystemClock.elapsedRealtime()
                        wifiNetwork = null
                        lastWifiLostAtMs = now
                        lastWifiChangeAtMs = now
                        wifiJob?.cancel()
                        wifi.value = null
                        publish()
                    }
                }
            },
        )
    }

    private fun isRealWifiNetwork(caps: NetworkCapabilities?): Boolean =
        caps != null &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)

    private fun extractSsid(caps: NetworkCapabilities?): String? =
        (caps?.transportInfo as? WifiInfo)
            ?.ssid
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID }

    @Suppress("DEPRECATION")
    private fun extractSsidFromManager(wifiManager: WifiManager?): String? =
        wifiManager?.connectionInfo
            ?.ssid
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID }

    private fun bluetoothContent(device: String, battery: Int, key: String) =
        IslandContent(
            key = key,
            source = IslandSourceType.CONNECTIVITY,
            priority = IslandPriority.CONNECTION,
            transientMs = 4_000L,
            title = device,
            subtitle =
                if (battery >= 0) {
                    context.getString(R.string.dynamic_island_bluetooth_battery, battery)
                } else {
                    context.getString(R.string.dynamic_island_bluetooth_connected)
                },
            shortLabel = if (battery >= 0) "$battery%" else null,
            progress = if (battery >= 0) battery / 100f else null,
            icon = context.getDrawable(R.drawable.ic_bluetooth_connected),
            accentColor =
                when {
                    battery in 0..10 -> COLOR_BT_BATTERY_CRITICAL
                    battery in 11..20 -> COLOR_BT_BATTERY_LOW
                    else -> COLOR_BLUETOOTH
                },
            animation = IslandAnimation.SignalWave,
        )

    /** Shows the hotspot state for a few seconds. */
    private fun showHotspot() {
        hotspotJob?.cancel()
        hotspotJob =
            scope.launch {
                delay(SHOW_MS)
                hotspot.value = null
                publish()
            }
    }

    /** Shows the Wi-Fi network for a few seconds. */
    private fun showWifi() {
        wifiJob?.cancel()
        wifiJob =
            scope.launch {
                delay(SHOW_MS)
                wifi.value = null
                publish()
            }
    }

    /** Shows the VPN (or the Bluetooth device) for a few seconds. */
    private fun showFor(isVpn: Boolean) {
        val job =
            scope.launch {
                delay(SHOW_MS)
                if (isVpn) vpn.value = null else bluetooth.value = null
                publish()
            }
        if (isVpn) {
            vpnJob?.cancel()
            vpnJob = job
        } else {
            bluetoothJob?.cancel()
            bluetoothJob = job
        }
    }

    private fun publish() {
        all.value = listOfNotNull(vpn.value, bluetooth.value, wifi.value, hotspot.value)
    }

    private companion object {
        // kept a while so they can wait their turn; the island shows each for 4 s
        const val SHOW_MS = 60_000L
        const val SOFTAP_RESTART_BLIP_MS = 5_000L
        const val WIFI_COOLDOWN_MS = 6_000L
        const val WIFI_RECONNECT_BLIP_MS = 8_000L
        const val HOTSPOT_COOLDOWN_MS = 6_000L
        const val COLOR_HOTSPOT = 0xFF34C759.toInt()
        const val COLOR_VPN = 0xFF5C6BC0.toInt()
        const val COLOR_BLUETOOTH = 0xFF2196F3.toInt()
        const val COLOR_BT_BATTERY_LOW = 0xFFFF9500.toInt()
        const val COLOR_BT_BATTERY_CRITICAL = 0xFFFF3B30.toInt()
        const val COLOR_WIFI = 0xFF03A9F4.toInt()
    }
}
