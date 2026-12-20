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

package com.android.systemui.cocoon.ui

import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.ui.graphics.vector.ImageVector
import com.android.systemui.cocoon.domain.CocoonInteractor
import com.android.systemui.cocoon.events.model.CocoonEvent

/** One stop of the pill: a single event, or all the notifications of one app. */
internal data class CocoonItem(val id: String, val events: List<CocoonEvent>) {
    val first: CocoonEvent
        get() = events.first()
}

/** A button. Without an [icon] the [label] is shown. */
internal class CocoonAction(val icon: ImageVector?, val label: String, val run: () -> Unit)

/** What a card and the pill say about an event. */
internal class CocoonContent(
    val icon: Drawable?,
    val title: String,
    val subtitle: String,
    val actions: List<CocoonAction> = emptyList(),
    /** When it arrived, shown at the top right of a card. */
    val time: String = "",
)

/** When a notification arrived, in words: "Just now", "5 min ago". */
internal fun arrived(notification: CocoonEvent.Notification, now: Long): String {
    val sbn = notification.sbn
    val time = sbn.notification.`when`.takeIf { it in 1..now } ?: sbn.postTime
    val minutes = (now - time).coerceAtLeast(0L) / DateUtils.MINUTE_IN_MILLIS
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} hr ago"
        else ->
            DateUtils.getRelativeTimeSpanString(time, now, DateUtils.DAY_IN_MILLIS).toString()
    }
}

/** Events the lock screen shows elsewhere, or that are not things to act on, are left out. */
internal fun cocoonItems(events: List<CocoonEvent>): List<CocoonItem> {
    val shown =
        events.filterNot {
            it is CocoonEvent.KeyguardIndication ||
                it is CocoonEvent.BiometricUnlock ||
                it is CocoonEvent.AppSwitch ||
                it is CocoonEvent.Charging
        }
    val result = mutableListOf<CocoonItem>()
    val apps = mutableSetOf<String>()
    for (event in shown) {
        if (event is CocoonEvent.Notification) {
            val app = "${event.sbn.userId}:${event.sbn.packageName}"
            if (apps.add(app)) {
                val all =
                    shown.filterIsInstance<CocoonEvent.Notification>()
                        .filter { "${it.sbn.userId}:${it.sbn.packageName}" == app }
                        .sortedByDescending { it.createdAt }
                result.add(CocoonItem("app:$app", all))
            }
        } else {
            result.add(CocoonItem(event.id, listOf(event)))
        }
    }
    return result
}

private fun duration(millis: Long) = DateUtils.formatElapsedTime(millis.coerceAtLeast(0L) / 1000L)

/** The icon that fits a button of an app's notification, if one does. */
private fun iconFor(label: String): ImageVector? {
    val text = label.lowercase()
    return when {
        "pause" in text -> Icons.Filled.Pause
        "resume" in text || "start" in text -> Icons.Filled.PlayArrow
        "stop" in text || "off" in text || "cancel" in text || "reset" in text ->
            Icons.Filled.PowerSettingsNew
        else -> null
    }
}

private fun buttons(
    actions: List<CocoonEvent.NotificationAction>,
    interactor: CocoonInteractor,
    allowedWhileLocked: Boolean,
): List<CocoonAction> =
    actions.take(3).map { action ->
        val label = action.label.toString()
        CocoonAction(iconFor(label), label) {
            action.action.actionIntent?.let { interactor.runAction(it, allowedWhileLocked) }
        }
    }

/** [now] is the wall clock, passed in so that running times are drawn again every second. */
internal fun cocoonContent(
    item: CocoonItem,
    interactor: CocoonInteractor,
    now: Long,
): CocoonContent {
    val event = item.first
    return when (event) {
        is CocoonEvent.Media ->
            CocoonContent(
                event.albumArt ?: event.appIcon,
                event.track,
                event.artist,
                listOf(
                    CocoonAction(Icons.Filled.SkipPrevious, "Previous") { interactor.skipPrev() },
                    CocoonAction(
                        if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (event.isPlaying) "Pause" else "Play",
                    ) {
                        interactor.togglePlayPause()
                    },
                    CocoonAction(Icons.Filled.SkipNext, "Next") { interactor.skipNext() },
                ),
            )
        is CocoonEvent.Notification -> {
            // Who it is from and one line of what it says; the newest stands for the app.
            val others = if (item.events.size > 1) "+${item.events.size - 1} · " else ""
            CocoonContent(
                event.senderIcon ?: event.appIcon,
                event.senderName ?: event.title ?: event.appName,
                event.text ?: event.appName,
                time = others + arrived(event, now),
            )
        }
        is CocoonEvent.Timer -> {
            val elapsedEnd = event.endElapsedRealtimeMs
            val left =
                when {
                    event.isPaused -> event.remainingMs ?: 0L
                    elapsedEnd != null -> elapsedEnd - SystemClock.elapsedRealtime()
                    else -> event.endTimeMs - now
                }
            CocoonContent(
                event.appIcon,
                duration(left),
                event.label.ifEmpty { "Timer" },
                buttons(event.actions, interactor, allowedWhileLocked = true),
            )
        }
        is CocoonEvent.Stopwatch ->
            CocoonContent(
                event.appIcon,
                if (event.isRunning) duration(now - event.startTimeMs) else "Paused",
                event.label.ifEmpty { "Stopwatch" },
                buttons(event.actions, interactor, allowedWhileLocked = true),
            )
        is CocoonEvent.Alarm ->
            CocoonContent(
                event.appIcon,
                event.label.ifEmpty { "Alarm" },
                if (event.isRinging) "Ringing" else DateUtils
                    .getRelativeTimeSpanString(event.triggerTimeMs, now, DateUtils.MINUTE_IN_MILLIS)
                    .toString(),
            )
        is CocoonEvent.AudioRecording ->
            CocoonContent(
                event.appIcon,
                event.appName.ifEmpty { "Recording" },
                event.state.name.lowercase().replaceFirstChar { it.uppercase() },
                buttons(event.actions, interactor, allowedWhileLocked = true),
            )
        is CocoonEvent.Call ->
            CocoonContent(
                event.callerPhoto ?: event.appIcon,
                event.callerName ?: event.number ?: "Call",
                event.callType.substringAfter(':'),
                buttons(event.actions, interactor, allowedWhileLocked = true),
            )
        is CocoonEvent.Torch ->
            CocoonContent(
                null,
                "Torch",
                "On",
                listOf(
                    CocoonAction(Icons.Filled.PowerSettingsNew, "Turn off") {
                        interactor.toggleTorch()
                    }
                ),
            )
        is CocoonEvent.PromotedOngoing ->
            CocoonContent(
                event.appIcon,
                event.title.ifEmpty { event.appName },
                event.text,
                // Buttons of other apps may do anything, so they wait for the phone to be unlocked.
                buttons(event.actions, interactor, allowedWhileLocked = false),
            )
        is CocoonEvent.RingerMode -> CocoonContent(null, event.label, "Ringer mode")
        is CocoonEvent.Bluetooth ->
            CocoonContent(
                event.deviceIcon,
                event.deviceName,
                if (event.batteryLevel >= 0) "${event.batteryLevel}%" else "Connected",
            )
        is CocoonEvent.Hotspot -> CocoonContent(null, "Hotspot", "${event.numDevices} connected")
        is CocoonEvent.Vpn -> CocoonContent(null, "VPN", "Connected")
        is CocoonEvent.Clipboard -> CocoonContent(null, "Clipboard", event.preview)
        is CocoonEvent.AospChip -> CocoonContent(null, "Ongoing", event.active.key)
        else -> CocoonContent(null, event.id.replace('_', ' '), "")
    }
}
