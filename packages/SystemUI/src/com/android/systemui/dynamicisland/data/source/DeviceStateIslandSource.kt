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

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.media.AudioManager
import android.net.ConnectivityManager
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.qs.tiles.LockdownModeState
import com.android.systemui.res.R
import com.android.systemui.statusbar.policy.BatteryController
import com.android.systemui.statusbar.policy.FlashlightController
import com.android.systemui.statusbar.policy.ZenModeController
import java.io.PrintWriter
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The state of the device: transient alerts for low battery (with a shortcut to Battery Saver),
 * Battery Saver, flashlight, Do Not Disturb, ringer mode (Ring/Vibrate/Silent), Airplane mode,
 * NFC, and lockdown mode.
 */
@SysUISingleton
class DeviceStateIslandSource
@Inject
constructor(
    private val context: Context,
    private val batteryController: BatteryController,
    flashlightController: FlashlightController,
    zenModeController: ZenModeController,
    private val activityStarter: ActivityStarter,
    @Main private val mainHandler: Handler,
    @Application private val scope: CoroutineScope,
) : IslandSource {

    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)

    private val lowBatteryPercent: Int =
        context.resources
            .getInteger(com.android.internal.R.integer.config_lowBatteryWarningLevel)
            .coerceAtLeast(DEFAULT_LOW_BATTERY_PERCENT)

    private val lowBattery = MutableStateFlow<IslandContent?>(null)
    private val batterySaver = MutableStateFlow<IslandContent?>(null)
    private val flashlight = MutableStateFlow<IslandContent?>(null)
    private val doNotDisturb = MutableStateFlow<IslandContent?>(null)
    private val ringer = MutableStateFlow<IslandContent?>(null)
    private val airplane = MutableStateFlow<IslandContent?>(null)
    private val nfc = MutableStateFlow<IslandContent?>(null)
    private val lockdown = MutableStateFlow<IslandContent?>(null)

    private var lowBatteryJob: Job? = null
    private var batterySaverJob: Job? = null
    private var flashlightJob: Job? = null
    private var dndJob: Job? = null
    private var ringerJob: Job? = null
    private var airplaneJob: Job? = null
    private var nfcJob: Job? = null
    private var lockdownJob: Job? = null

    private var lowBatterySeq = 0
    private var batterySaverSeq = 0
    private var flashlightSeq = 0
    private var dndSeq = 0
    private var ringerSeq = 0
    private var airplaneSeq = 0
    private var nfcSeq = 0
    private var lockdownSeq = 0

    private var lastLowBatteryBucket: Int? = null
    private var powerSaveWasOn = batteryController.isPowerSave
    private var flashlightWasOn = flashlightController.isEnabled
    private var dndWasOn = zenModeController.zen != Settings.Global.ZEN_MODE_OFF
    private var lastRingerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    private var airplaneWasOn =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    private var nfcWasOn = runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }.getOrDefault(false)
    private var lockdownWasActive = currentLockdown()

    // Held as strong fields: FlashlightControllerImpl stores listeners in WeakReferences!
    private val flashlightListener =
        object : FlashlightController.FlashlightListener {
            override fun onFlashlightChanged(enabled: Boolean) {
                when {
                    !enabled -> {
                        flashlightJob?.cancel()
                        flashlight.value = null
                    }
                    !flashlightWasOn && ExtSettings.DYNAMIC_ISLAND_FLASHLIGHT.get(context) -> {
                        flashlight.value =
                            IslandContent(
                                key = "flashlight-${++flashlightSeq}",
                                source = IslandSourceType.CONNECTIVITY,
                                priority = IslandPriority.STATUS,
                                transientMs = STATUS_TRANSIENT_MS,
                                title = context.getString(R.string.dynamic_island_flashlight),
                                subtitle = context.getString(R.string.dynamic_island_on),
                                icon = context.getDrawable(R.drawable.vd_flashlight_on),
                                accentColor = COLOR_FLASHLIGHT,
                                animation = IslandAnimation.FlashBeam,
                                actions =
                                    listOf(
                                        IslandAction(
                                            context.getString(R.string.dynamic_island_turn_off),
                                            null,
                                        ) {
                                            flashlightController.setFlashlight(false)
                                        }
                                    ),
                            )
                        showFlashlight()
                    }
                }
                flashlightWasOn = enabled
                publish()
            }

            override fun onFlashlightError() {
                flashlightJob?.cancel()
                flashlight.value = null
                flashlightWasOn = false
                publish()
            }

            override fun onFlashlightAvailabilityChanged(available: Boolean) {
                if (!available && flashlightWasOn) {
                    flashlightJob?.cancel()
                    flashlight.value = null
                    flashlightWasOn = false
                    publish()
                }
            }
        }

    private val stateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    AudioManager.RINGER_MODE_CHANGED_ACTION -> onRingerModeChanged()
                    Intent.ACTION_AIRPLANE_MODE_CHANGED -> onAirplaneModeChanged()
                    NfcAdapter.ACTION_ADAPTER_STATE_CHANGED -> {
                        val state = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF)
                        onNfcStateChanged(state)
                    }
                }
            }
        }

    private val all = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = all

    init {
        batteryController.addCallback(
            object : BatteryController.BatteryStateChangeCallback {
                override fun onBatteryLevelChanged(level: Int, pluggedIn: Boolean, charging: Boolean) {
                    val bucket = if (!charging) lowBatteryBucket(level) else null
                    when {
                        bucket == null -> {
                            lowBatteryJob?.cancel()
                            lowBattery.value = null
                            lastLowBatteryBucket = null
                        }
                        bucket != lastLowBatteryBucket -> {
                            lastLowBatteryBucket = bucket
                            if (!ExtSettings.DYNAMIC_ISLAND_LOW_BATTERY.get(context)) {
                                lowBatteryJob?.cancel()
                                lowBattery.value = null
                                publish()
                                return
                            }
                            val accent = if (level <= 10) COLOR_LOW_BATTERY_CRITICAL else COLOR_LOW_BATTERY
                            lowBattery.value =
                                IslandContent(
                                    key = "low-battery-${++lowBatterySeq}",
                                    source = IslandSourceType.CONNECTIVITY,
                                    priority = IslandPriority.LOW_BATTERY,
                                    transientMs = LOW_BATTERY_TRANSIENT_MS,
                                    title = context.getString(R.string.dynamic_island_low_battery),
                                    subtitle = "$level%",
                                    shortLabel = "$level%",
                                    icon = context.getDrawable(android.R.drawable.ic_lock_idle_low_battery),
                                    accentColor = accent,
                                    progress = level / 100f,
                                    animation = IslandAnimation.LowBatteryAlert,
                                    onTap = { openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) },
                                    actions =
                                        listOf(
                                            IslandAction(
                                                context.getString(R.string.dynamic_island_battery_saver),
                                                context.getDrawable(R.drawable.ic_power_saver),
                                            ) {
                                                if (!batteryController.isPowerSave) {
                                                    batteryController.setPowerSaveMode(true)
                                                } else {
                                                    openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                                                }
                                                lowBatteryJob?.cancel()
                                                lowBattery.value = null
                                                publish()
                                            }
                                        ),
                                )
                            showLowBattery()
                        }
                    }
                    publish()
                }

                override fun onPowerSaveChanged(isPowerSave: Boolean) {
                    when {
                        !isPowerSave -> {
                            batterySaverJob?.cancel()
                            batterySaver.value = null
                        }
                        !powerSaveWasOn && ExtSettings.DYNAMIC_ISLAND_BATTERY_SAVER.get(context) -> {
                            batterySaver.value =
                                IslandContent(
                                    key = "battery-saver-${++batterySaverSeq}",
                                    source = IslandSourceType.CONNECTIVITY,
                                    priority = IslandPriority.STATUS,
                                    transientMs = STATUS_TRANSIENT_MS,
                                    title = context.getString(R.string.dynamic_island_battery_saver_on),
                                    subtitle = context.getString(R.string.dynamic_island_battery_saver_summary),
                                    icon = context.getDrawable(R.drawable.ic_power_saver),
                                    accentColor = COLOR_BATTERY_SAVER,
                                    animation = IslandAnimation.CheckBurst,
                                    onTap = { openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) },
                                    actions =
                                        listOf(
                                            IslandAction(
                                                context.getString(R.string.dynamic_island_turn_off),
                                                null,
                                            ) {
                                                batteryController.setPowerSaveMode(false)
                                                batterySaverJob?.cancel()
                                                batterySaver.value = null
                                                publish()
                                            }
                                        ),
                                )
                            showBatterySaver()
                        }
                    }
                    powerSaveWasOn = isPowerSave
                    publish()
                }

                override fun dump(pw: PrintWriter, args: Array<String>) {}
            }
        )

        // Use hasFlashlight() (not isAvailable, which is false at boot until async camera init
        // finishes) and register our strongly-referenced listener so WeakReference doesn't GC it.
        if (flashlightController.hasFlashlight()) {
            flashlightController.addCallback(flashlightListener)
        }

        zenModeController.addCallback(
            object : ZenModeController.Callback {
                override fun onZenChanged(zen: Int) {
                    val on = zen != Settings.Global.ZEN_MODE_OFF
                    when {
                        !on -> {
                            dndJob?.cancel()
                            doNotDisturb.value = null
                        }
                        !dndWasOn && ExtSettings.DYNAMIC_ISLAND_DND.get(context) -> {
                            doNotDisturb.value =
                                IslandContent(
                                    key = "dnd-${++dndSeq}",
                                    source = IslandSourceType.CONNECTIVITY,
                                    priority = IslandPriority.STATUS,
                                    transientMs = STATUS_TRANSIENT_MS,
                                    title = context.getString(R.string.dynamic_island_dnd),
                                    subtitle = context.getString(R.string.dynamic_island_on),
                                    icon = context.getDrawable(R.drawable.ic_qs_dnd_on),
                                    accentColor = COLOR_DND,
                                    animation = IslandAnimation.DndMoon,
                                    actions =
                                        listOf(
                                            IslandAction(
                                                context.getString(R.string.dynamic_island_turn_off),
                                                null,
                                            ) {
                                                zenModeController.setZen(
                                                    Settings.Global.ZEN_MODE_OFF,
                                                    null,
                                                    "DynamicIsland",
                                                )
                                            }
                                        ),
                                )
                            showDnd()
                        }
                    }
                    dndWasOn = on
                    publish()
                }
            }
        )

        val filter =
            IntentFilter().apply {
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
            }
        context.registerReceiver(stateReceiver, filter, Context.RECEIVER_EXPORTED)
    }

    init {
        context.contentResolver.registerContentObserver(
            LockdownModeState.uri(),
            false,
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) = onLockdownChanged()
            },
            UserHandle.USER_ALL,
        )
    }

    private fun onRingerModeChanged() {
        val am = audioManager ?: return
        val mode = am.ringerMode
        if (mode == lastRingerMode) return
        lastRingerMode = mode
        if (!ExtSettings.DYNAMIC_ISLAND_RINGER.get(context)) return

        val (titleRes, subtitleRes, iconRes, accent, actionLabelRes, targetMode) =
            when (mode) {
                AudioManager.RINGER_MODE_SILENT ->
                    RingerSpec(
                        R.string.dynamic_island_ringer_silent,
                        R.string.dynamic_island_ringer_silent_summary,
                        R.drawable.ic_volume_ringer_mute,
                        COLOR_RINGER_SILENT,
                        R.string.dynamic_island_ringer_unmute,
                        AudioManager.RINGER_MODE_NORMAL,
                    )
                AudioManager.RINGER_MODE_VIBRATE ->
                    RingerSpec(
                        R.string.dynamic_island_ringer_vibrate,
                        R.string.dynamic_island_ringer_vibrate_summary,
                        R.drawable.ic_volume_ringer_vibrate,
                        COLOR_RINGER_VIBRATE,
                        R.string.dynamic_island_ringer_unmute,
                        AudioManager.RINGER_MODE_NORMAL,
                    )
                else ->
                    RingerSpec(
                        R.string.dynamic_island_ringer_normal,
                        R.string.dynamic_island_ringer_normal_summary,
                        R.drawable.ic_volume_ringer,
                        COLOR_RINGER_NORMAL,
                        R.string.dynamic_island_ringer_mute,
                        AudioManager.RINGER_MODE_SILENT,
                    )
            }

        ringer.value =
            IslandContent(
                key = "ringer-${++ringerSeq}",
                source = IslandSourceType.CONNECTIVITY,
                priority = IslandPriority.STATUS,
                transientMs = STATUS_TRANSIENT_MS,
                title = context.getString(titleRes),
                subtitle = context.getString(subtitleRes),
                icon = context.getDrawable(iconRes),
                accentColor = accent,
                animation = IslandAnimation.CheckBurst,
                onTap = { openSettings(Settings.ACTION_SOUND_SETTINGS) },
                actions =
                    listOf(
                        IslandAction(context.getString(actionLabelRes), null) {
                            runCatching { am.ringerMode = targetMode }
                        }
                    ),
            )
        showRinger()
        publish()
    }

    private fun onAirplaneModeChanged() {
        val on =
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        when {
            !on -> {
                airplaneJob?.cancel()
                airplane.value = null
            }
            !airplaneWasOn && ExtSettings.DYNAMIC_ISLAND_AIRPLANE.get(context) -> {
                airplane.value =
                    IslandContent(
                        key = "airplane-${++airplaneSeq}",
                        source = IslandSourceType.CONNECTIVITY,
                        priority = IslandPriority.STATUS,
                        transientMs = STATUS_TRANSIENT_MS,
                        title = context.getString(R.string.dynamic_island_airplane),
                        subtitle = context.getString(R.string.dynamic_island_airplane_summary),
                        icon = context.getDrawable(R.drawable.qs_airplane_icon_on),
                        accentColor = COLOR_AIRPLANE,
                        animation = IslandAnimation.SignalWave,
                        onTap = { openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
                        actions =
                            listOf(
                                IslandAction(
                                    context.getString(R.string.dynamic_island_turn_off),
                                    null,
                                ) {
                                    runCatching { connectivityManager?.setAirplaneMode(false) }
                                    airplaneJob?.cancel()
                                    airplane.value = null
                                    publish()
                                }
                            ),
                    )
                showAirplane()
            }
        }
        airplaneWasOn = on
        publish()
    }

    private fun onNfcStateChanged(state: Int) {
        when (state) {
            NfcAdapter.STATE_OFF -> {
                nfcJob?.cancel()
                nfc.value = null
                nfcWasOn = false
                publish()
            }
            NfcAdapter.STATE_ON -> {
                if (!nfcWasOn && ExtSettings.DYNAMIC_ISLAND_NFC.get(context)) {
                    nfc.value =
                        IslandContent(
                            key = "nfc-${++nfcSeq}",
                            source = IslandSourceType.CONNECTIVITY,
                            priority = IslandPriority.STATUS,
                            transientMs = STATUS_TRANSIENT_MS,
                            title = context.getString(R.string.dynamic_island_nfc),
                            subtitle = context.getString(R.string.dynamic_island_nfc_summary),
                            icon = context.getDrawable(R.drawable.ic_qs_nfc),
                            accentColor = COLOR_NFC,
                            animation = IslandAnimation.SignalWave,
                            onTap = { openSettings(Settings.ACTION_NFC_SETTINGS) },
                            actions =
                                listOf(
                                    IslandAction(
                                        context.getString(R.string.dynamic_island_turn_off),
                                        null,
                                    ) {
                                        runCatching { NfcAdapter.getDefaultAdapter(context)?.disable() }
                                        nfcJob?.cancel()
                                        nfc.value = null
                                        publish()
                                    }
                                ),
                        )
                    showNfc()
                }
                nfcWasOn = true
                publish()
            }
        }
    }

    private data class RingerSpec(
        val titleRes: Int,
        val subtitleRes: Int,
        val iconRes: Int,
        val accent: Int,
        val actionLabelRes: Int,
        val targetMode: Int,
    )

    private fun lowBatteryBucket(level: Int): Int? =
        when {
            level <= 0 || level > lowBatteryPercent -> null
            level <= 5 -> 5
            level <= 10 -> 10
            level <= 15 -> 15
            else -> lowBatteryPercent
        }

    private fun showLowBattery() {
        lowBatteryJob?.cancel()
        lowBatteryJob =
            scope.launch {
                delay(SHOW_MS)
                lowBattery.value = null
                publish()
            }
    }

    private fun showBatterySaver() {
        batterySaverJob?.cancel()
        batterySaverJob =
            scope.launch {
                delay(SHOW_MS)
                batterySaver.value = null
                publish()
            }
    }

    private fun showFlashlight() {
        flashlightJob?.cancel()
        flashlightJob =
            scope.launch {
                delay(SHOW_MS)
                flashlight.value = null
                publish()
            }
    }

    private fun showDnd() {
        dndJob?.cancel()
        dndJob =
            scope.launch {
                delay(SHOW_MS)
                doNotDisturb.value = null
                publish()
            }
    }

    private fun showRinger() {
        ringerJob?.cancel()
        ringerJob =
            scope.launch {
                delay(SHOW_MS)
                ringer.value = null
                publish()
            }
    }

    private fun showAirplane() {
        airplaneJob?.cancel()
        airplaneJob =
            scope.launch {
                delay(SHOW_MS)
                airplane.value = null
                publish()
            }
    }

    private fun showNfc() {
        nfcJob?.cancel()
        nfcJob =
            scope.launch {
                delay(SHOW_MS)
                nfc.value = null
                publish()
            }
    }

    private fun currentLockdown() = LockdownModeState.isActive(context, ActivityManager.getCurrentUser())

    /** Lockdown mode was switched on or off: say so for a few seconds. */
    private fun onLockdownChanged() {
        val active = currentLockdown()
        if (active == lockdownWasActive) return
        lockdownWasActive = active
        if (!ExtSettings.DYNAMIC_ISLAND_LOCKDOWN.get(context)) {
            // Switched off in Dynamic Island settings; drop anything still on screen.
            lockdownJob?.cancel()
            lockdown.value = null
            publish()
            return
        }
        lockdown.value =
            IslandContent(
                key = "lockdown-${++lockdownSeq}",
                source = IslandSourceType.CONNECTIVITY,
                priority = IslandPriority.LOCKDOWN,
                transientMs = STATUS_TRANSIENT_MS,
                title =
                    context.getString(
                        if (active) R.string.dynamic_island_lockdown_on
                        else R.string.dynamic_island_lockdown_off
                    ),
                subtitle =
                    context.getString(
                        if (active) R.string.dynamic_island_lockdown_on_summary
                        else R.string.dynamic_island_lockdown_off_summary
                    ),
                icon = context.getDrawable(R.drawable.ic_qs_lockdown),
                accentColor = if (active) COLOR_LOCKDOWN_ON else COLOR_LOCKDOWN_OFF,
                animation = IslandAnimation.ShieldPulse,
            )
        publish()
        lockdownJob?.cancel()
        lockdownJob =
            scope.launch {
                delay(SHOW_MS)
                lockdown.value = null
                publish()
            }
    }

    private fun openSettings(action: String) {
        activityStarter.postStartActivityDismissingKeyguard(
            Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            0,
        )
    }

    private fun publish() {
        all.value =
            listOfNotNull(
                lockdown.value,
                lowBattery.value,
                batterySaver.value,
                airplane.value,
                ringer.value,
                nfc.value,
                flashlight.value,
                doNotDisturb.value,
            )
    }

    private companion object {
        const val DEFAULT_LOW_BATTERY_PERCENT = 15
        const val STATUS_TRANSIENT_MS = 4_000L
        const val LOW_BATTERY_TRANSIENT_MS = 5_000L
        // kept a while so they can wait their turn; the island shows each for a few seconds
        const val SHOW_MS = 60_000L
        const val COLOR_LOW_BATTERY = 0xFFFF9500.toInt()
        const val COLOR_LOW_BATTERY_CRITICAL = 0xFFFF3B30.toInt()
        const val COLOR_BATTERY_SAVER = 0xFF34C759.toInt()
        const val COLOR_FLASHLIGHT = 0xFFFFCC00.toInt()
        const val COLOR_DND = 0xFF7C4DFF.toInt()
        const val COLOR_RINGER_SILENT = 0xFFFF453A.toInt()
        const val COLOR_RINGER_VIBRATE = 0xFFFF9F0A.toInt()
        const val COLOR_RINGER_NORMAL = 0xFF34C759.toInt()
        const val COLOR_AIRPLANE = 0xFFFF9F0A.toInt()
        const val COLOR_NFC = 0xFF0A84FF.toInt()
        const val COLOR_LOCKDOWN_ON = 0xFFFF3B30.toInt()
        const val COLOR_LOCKDOWN_OFF = 0xFF34C759.toInt()
    }
}
