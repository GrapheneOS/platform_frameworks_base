package com.android.systemui.cocoon.shared

import android.net.Uri
import com.android.systemui.cocoon.model.ChargerReadings
import com.android.systemui.cocoon.events.model.CocoonEvent
import kotlinx.coroutines.flow.StateFlow

val EVENT_TYPE_IDS: Map<Class<out CocoonEvent>, String> =
    mapOf(
        CocoonEvent.AudioRecording::class.java to "audio_recording",
        CocoonEvent.PromotedOngoing::class.java to "promoted_ongoing",
        CocoonEvent.Sports::class.java to "sports",
        CocoonEvent.Media::class.java to "media",
        CocoonEvent.Call::class.java to "call",
        CocoonEvent.Bluetooth::class.java to "bluetooth",
        CocoonEvent.Hotspot::class.java to "hotspot",
        CocoonEvent.Charging::class.java to "charging",
        CocoonEvent.Alarm::class.java to "alarm",
        CocoonEvent.Timer::class.java to "timer",
        CocoonEvent.Stopwatch::class.java to "stopwatch",
        CocoonEvent.RingerMode::class.java to "ringer",
        CocoonEvent.Vpn::class.java to "vpn",
        CocoonEvent.Clipboard::class.java to "clipboard",
        CocoonEvent.Notification::class.java to "notification",
        CocoonEvent.AppSwitch::class.java to "app_switch",
        CocoonEvent.Torch::class.java to "torch",
        CocoonEvent.BiometricUnlock::class.java to "biometric_unlock",
        CocoonEvent.AospChip::class.java to "aosp_chip",
    )

interface CocoonActions {
    val chargerReadings: StateFlow<ChargerReadings?>
    val onFocusableRequested: ((Boolean) -> Unit)?
        get() = null
    fun collapseCocoon()
    fun dismissEvent(event: CocoonEvent)
    fun togglePlayPause()
    fun skipNext()
    fun skipPrev()
    fun seekTo(position: Long)
    fun sendCustomAction(action: String)
    fun openMediaOutputSwitcher()
    fun openMediaApp()
    fun disconnectBluetooth(address: String)
    fun setRingerMode(mode: Int)
    fun toggleTorch()
    fun setTorchLevel(level: Int)
    fun setTorchLevelTemporary(level: Int)
    fun copyToClipboard(text: String)
    fun copyUriToClipboard(uri: Uri)
    fun openUrl(url: String)
    fun removeClipboardItem(id: Long)
    fun switchToApp(taskId: Int)
    fun killApp(taskId: Int)
    fun onNotificationInteraction(eventId: String)
    fun onNotificationInteractionEnd(eventId: String)
    fun onNotificationAlertInteractionStart(eventId: String)
    fun onNotificationAlertInteractionEnd(eventId: String)
    fun launchNotificationDismissingKeyguard(event: CocoonEvent.Notification)
}
