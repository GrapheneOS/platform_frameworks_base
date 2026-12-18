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

package com.android.systemui.statusbar.pipeline.wifi.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest

/** What Wi-Fi is busy with, for quick settings to show it as they do for Bluetooth. */
enum class WifiLink {
    /** Nothing: off, on without a network, or connected for a while. */
    IDLE,
    TURNING_ON,
    CONNECTING,
    /** Connected just now, long enough to animate it. */
    JUST_CONNECTED,
}

private enum class RawLink {
    IDLE,
    TURNING_ON,
    CONNECTING,
    CONNECTED,
}

private const val JUST_CONNECTED_MILLIS = 1200L

@OptIn(ExperimentalCoroutinesApi::class)
fun wifiLinkFlow(context: Context): Flow<WifiLink> = flow {
    var wasConnecting = false
    rawLinkFlow(context)
        .distinctUntilChanged()
        .transformLatest { link ->
            when (link) {
                RawLink.CONNECTING -> {
                    wasConnecting = true
                    emit(WifiLink.CONNECTING)
                }
                RawLink.CONNECTED -> {
                    if (wasConnecting) {
                        wasConnecting = false
                        emit(WifiLink.JUST_CONNECTED)
                        delay(JUST_CONNECTED_MILLIS)
                    }
                    emit(WifiLink.IDLE)
                }
                RawLink.TURNING_ON -> emit(WifiLink.TURNING_ON)
                RawLink.IDLE -> {
                    wasConnecting = false
                    emit(WifiLink.IDLE)
                }
            }
        }
        .collect { emit(it) }
}

/** The state from the sticky broadcasts of Wi-Fi, which tell it at once when registering. */
private fun rawLinkFlow(context: Context): Flow<RawLink> = callbackFlow {
    var wifiState = WifiManager.WIFI_STATE_UNKNOWN
    var networkState: NetworkInfo.DetailedState? = null

    fun send() {
        trySend(
            when {
                wifiState == WifiManager.WIFI_STATE_ENABLING -> RawLink.TURNING_ON
                wifiState == WifiManager.WIFI_STATE_DISABLING ||
                    wifiState == WifiManager.WIFI_STATE_DISABLED -> RawLink.IDLE
                else ->
                    when (networkState) {
                        NetworkInfo.DetailedState.CONNECTING,
                        NetworkInfo.DetailedState.AUTHENTICATING,
                        NetworkInfo.DetailedState.OBTAINING_IPADDR -> RawLink.CONNECTING
                        NetworkInfo.DetailedState.CONNECTED -> RawLink.CONNECTED
                        else -> RawLink.IDLE
                    }
            }
        )
    }

    val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                if (intent.action == WifiManager.WIFI_STATE_CHANGED_ACTION) {
                    wifiState =
                        intent.getIntExtra(
                            WifiManager.EXTRA_WIFI_STATE,
                            WifiManager.WIFI_STATE_UNKNOWN,
                        )
                } else {
                    networkState =
                        intent
                            .getParcelableExtra(
                                WifiManager.EXTRA_NETWORK_INFO,
                                NetworkInfo::class.java,
                            )
                            ?.detailedState
                }
                send()
            }
        }
    send()
    context.registerReceiver(
        receiver,
        IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        },
        Context.RECEIVER_NOT_EXPORTED,
    )
    awaitClose { context.unregisterReceiver(receiver) }
}
