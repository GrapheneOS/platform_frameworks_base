/*
 * Copyright (C) 2026 The Android Open Source Project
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
import android.content.Intent
import android.content.IntentFilter
import android.ext.power.BatteryChargeLimit
import android.os.BatteryManager
import android.os.UserHandle
import android.text.format.DateUtils
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.power.ChargeModeController
import com.android.systemui.res.R
import com.android.systemui.statusbar.policy.BatteryController
import java.io.PrintWriter
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A short "Charging 82%" when a charger is plugged in. */
@SysUISingleton
class ChargingIslandSource
@Inject
constructor(
    private val context: Context,
    batteryController: BatteryController,
    @Application private val scope: CoroutineScope,
) : IslandSource {

    private val state = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = state

    private var wasPluggedIn: Boolean? = null
    private var hideJob: Job? = null
    private var seq = 0

    init {
        batteryController.addCallback(
            object : BatteryController.BatteryStateChangeCallback {
                override fun onBatteryLevelChanged(level: Int, pluggedIn: Boolean, charging: Boolean) {
                    val was = wasPluggedIn
                    wasPluggedIn = pluggedIn
                    when {
                        // Not at boot (was == null), only when a charger is connected
                        pluggedIn && was == false -> show(level)
                        !pluggedIn -> hide()
                    }
                }

                override fun dump(pw: PrintWriter, args: Array<String>) {}
            }
        )
    }

    private fun show(level: Int) {
        val mode = BatteryChargeLimit.getMode(context)
        val optimizationOn = BatteryChargeLimit.isOptimizationEnabled(context)
        val actions =
            if (optimizationOn && level < 100) {
                listOf(
                    IslandAction(
                        label = context.getString(R.string.dynamic_island_charge_full_once),
                        icon = context.getDrawable(R.drawable.ic_qs_charge_full),
                    ) {
                        context.sendBroadcastAsUser(
                            Intent(ChargeModeController.ACTION_CHARGE_FULL_ONCE)
                                .setPackage(context.packageName),
                            UserHandle.SYSTEM,
                        )
                    }
                )
            } else {
                emptyList()
            }
        state.value =
            listOf(
                IslandContent(
                    key = "charging-${++seq}",
                    source = IslandSourceType.CHARGING,
                    priority = IslandPriority.CHARGING,
                    transientMs = 4_000L,
                    title = context.getString(R.string.dynamic_island_charging),
                    subtitle = levelText(level, mode),
                    shortLabel = "$level%",
                    icon = context.getDrawable(android.R.drawable.ic_lock_idle_charging),
                    progress = level / 100f,
                    actions = actions,
                    animation = IslandAnimation.Charging,
                )
            )
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(SHOW_MS)
            state.value = emptyList()
        }
    }

    /** "63%", "63% · limit 80%", "63% · until alarm", or "63% · full in 40 min". */
    private fun levelText(level: Int, mode: Int): String {
        val limit = BatteryChargeLimit.CHARGE_LEVEL
        if (mode == BatteryChargeLimit.MODE_LIMIT) {
            return if (level >= limit) {
                context.getString(R.string.dynamic_island_charging_limit_reached, limit)
            } else {
                context.getString(R.string.dynamic_island_charging_limit_active, level, limit)
            }
        }
        if (mode == BatteryChargeLimit.MODE_UNTIL_ALARM) {
            return context.getString(R.string.dynamic_island_charging_until_alarm, level)
        }
        val remainingMs =
            context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1L
        val watts = liveWatts()
        return when {
            remainingMs > 0 && level < 100 ->
                context.getString(
                    R.string.dynamic_island_time_to_full,
                    level,
                    DateUtils.formatDuration(remainingMs),
                )
            watts != null -> String.format("%d%% · %.1f W", level, watts)
            else -> "$level%"
        }
    }

    private fun liveWatts(): Float? {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return null
        val battery =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return null
        val voltageMv = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (voltageMv <= 0 || currentUa == Int.MIN_VALUE) return null
        val watts = kotlin.math.abs(currentUa / 1_000_000f) * (voltageMv / 1_000f)
        return watts.takeIf { it >= 0.5f }
    }

    private fun hide() {
        hideJob?.cancel()
        state.value = emptyList()
    }

    private companion object {
        // kept a while so it can wait its turn; the island shows it for 4 s
        const val SHOW_MS = 60_000L
    }
}
