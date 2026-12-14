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

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import android.util.Log
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandActionStyle
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.res.R
import com.android.systemui.statusbar.NotificationListener
import com.android.systemui.statusbar.NotificationListener.NotificationHandler
import com.android.systemui.statusbar.phone.ongoingcall.domain.interactor.OngoingCallInteractor
import com.android.systemui.statusbar.phone.ongoingcall.shared.model.OngoingCallModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * Calls: ringing (green answer and red decline buttons), dialing and ongoing (red hang-up,
 * mute/unmute with mic icon, and live audio route indicator + switcher with Earpiece / Speaker /
 * Bluetooth / Headset icons). Works for both [Notification.CallStyle] calls (including Gdialer)
 * and fallback [OngoingCallModel.InCall] sessions.
 */
@SysUISingleton
class CallIslandSource
@Inject
constructor(
    private val context: Context,
    ongoingCallInteractor: OngoingCallInteractor,
    notificationListener: NotificationListener,
) : IslandSource {

    private enum class CallRouteKind {
        EARPIECE,
        SPEAKER,
        BLUETOOTH,
        HEADSET,
    }

    private data class CallAudioState(
        val routeKind: CallRouteKind = CallRouteKind.EARPIECE,
        val deviceName: String? = null,
        val isMuted: Boolean = false,
    )

    private data class ParsedCall(
        val sbnKey: String,
        val packageName: String,
        val title: CharSequence,
        val incoming: Boolean,
        val screening: Boolean,
        val showsChronometer: Boolean,
        val whenMs: Long,
        val contentIntent: PendingIntent?,
        val baseActions: List<IslandAction>,
        val dialerMuteIntent: PendingIntent?,
        val dialerIsMuted: Boolean?,
        val dialerSpeakerIntent: PendingIntent?,
        val dialerIsSpeaker: Boolean?,
    )

    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val callNotifications = MutableStateFlow<Map<String, ParsedCall>>(emptyMap())
    private val audioState = MutableStateFlow(readAudioState())

    init {
        notificationListener.addNotificationHandler(
            object : NotificationHandler {
                override fun onNotificationPosted(sbn: StatusBarNotification, map: RankingMap) {
                    val parsed = parseCall(sbn)
                    callNotifications.value =
                        if (parsed == null) callNotifications.value - sbn.key
                        else callNotifications.value + (sbn.key to parsed)
                    if (parsed != null) refreshAudioState()
                }

                override fun onNotificationRemoved(sbn: StatusBarNotification, map: RankingMap) {
                    callNotifications.value = callNotifications.value - sbn.key
                }

                override fun onNotificationRemoved(
                    sbn: StatusBarNotification,
                    map: RankingMap,
                    reason: Int,
                ) {
                    callNotifications.value = callNotifications.value - sbn.key
                }

                override fun onNotificationRankingUpdate(map: RankingMap) {}

                override fun onNotificationsInitialized() {}
            }
        )

        audioManager?.addOnCommunicationDeviceChangedListener(context.mainExecutor) {
            refreshAudioState()
        }

        val micFilter = IntentFilter(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED)
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    refreshAudioState()
                }
            },
            micFilter,
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    override val content: Flow<List<IslandContent>> =
        combine(
            ongoingCallInteractor.ongoingCallState,
            callNotifications,
            audioState,
        ) { state, notifications, audio ->
            val fromNotifications = notifications.values.map { buildCallContent(it, audio) }
            val fromState =
                if (state is OngoingCallModel.InCall && fromNotifications.none { it.key != RINGING_KEY }) {
                    val runningMs = (System.currentTimeMillis() - state.startTimeMs).coerceAtLeast(0)
                    val routeLabel = audioRouteLabel(audio.routeKind, audio.deviceName)
                    listOf(
                        IslandContent(
                            key = "call",
                            source = IslandSourceType.CALLS,
                            priority = IslandPriority.ONGOING_CALL,
                            title = state.appName,
                            subtitle = "${context.getString(R.string.dynamic_island_ongoing_call)} · $routeLabel",
                            icon = context.appIcon(state.packageName),
                            iconIsMonochrome = false,
                            badge = audioRouteIcon(audio.routeKind),
                            badgeIsMonochrome = true,
                            chronometerBase = SystemClock.elapsedRealtime() - runningMs,
                            actions = buildOngoingControls(null, null, null, null, audio),
                            onTap = state.intent?.let { intent -> { intent.sendSafely() } },
                            longRunning = true,
                            animation = IslandAnimation.Pulse,
                        )
                    )
                } else {
                    emptyList()
                }
            fromNotifications + fromState
        }

    /** Whether this notification is a call the island shows. */
    fun isIslandCall(sbn: StatusBarNotification): Boolean =
        try {
            parseCall(sbn) != null
        } catch (e: Exception) {
            false
        }

    private fun parseCall(sbn: StatusBarNotification): ParsedCall? {
        val n = sbn.notification
        if (n.category != Notification.CATEGORY_CALL) return null
        val extras = n.extras
        val callType = extras.getInt(Notification.EXTRA_CALL_TYPE, 0)
        if (callType == 0) return null // not a call style notification
        val incoming = callType == Notification.CallStyle.CALL_TYPE_INCOMING
        val screening = callType == Notification.CallStyle.CALL_TYPE_SCREENING
        val person = extras.getParcelable(Notification.EXTRA_CALL_PERSON, android.app.Person::class.java)
        val title =
            person?.name?.takeIf { it.isNotBlank() }
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                ?: context.appLabel(sbn.packageName)

        // CallStyle puts the decline / hang-up button first and the answer button last
        val buttons = n.actions.orEmpty().filter { it.actionIntent != null }
        val baseActions =
            buttons.mapIndexed { i, action ->
                val style =
                    when {
                        i == 0 -> IslandActionStyle.Negative
                        incoming && i == buttons.lastIndex -> IslandActionStyle.Positive
                        else -> IslandActionStyle.Neutral
                    }
                IslandAction(
                    label = action.title,
                    icon = actionIcon(style, action),
                    style = style,
                ) {
                    action.actionIntent.sendSafely()
                }
            }

        val muteIntent =
            extras.getParcelable("com.graphium.dialer.extra.MUTE_INTENT", PendingIntent::class.java)
        val hasMute = extras.containsKey("com.graphium.dialer.extra.IS_MUTED")
        val speakerIntent =
            extras.getParcelable("com.graphium.dialer.extra.SPEAKER_INTENT", PendingIntent::class.java)
        val hasSpeaker = extras.containsKey("com.graphium.dialer.extra.IS_SPEAKER")

        return ParsedCall(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            title = title,
            incoming = incoming,
            screening = screening,
            showsChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER),
            whenMs = n.`when`,
            contentIntent = n.contentIntent,
            baseActions = baseActions,
            dialerMuteIntent = muteIntent,
            dialerIsMuted = if (hasMute) extras.getBoolean("com.graphium.dialer.extra.IS_MUTED") else null,
            dialerSpeakerIntent = speakerIntent,
            dialerIsSpeaker = if (hasSpeaker) extras.getBoolean("com.graphium.dialer.extra.IS_SPEAKER") else null,
        )
    }

    private fun buildCallContent(call: ParsedCall, audio: CallAudioState): IslandContent {
        val effectiveRoute = resolveRouteKind(audio, call.dialerIsSpeaker)
        val routeLabel = audioRouteLabel(effectiveRoute, if (effectiveRoute == CallRouteKind.BLUETOOTH) audio.deviceName else null)
        val baseSubtitle =
            context.getString(
                when {
                    call.incoming -> R.string.dynamic_island_incoming_call
                    call.screening -> R.string.dynamic_island_incoming_call
                    call.showsChronometer -> R.string.dynamic_island_ongoing_call
                    else -> R.string.dynamic_island_calling
                }
            )
        val subtitle =
            if (!call.incoming && !call.screening) "$baseSubtitle · $routeLabel" else baseSubtitle

        val controls =
            if (!call.incoming) {
                buildOngoingControls(
                    call.dialerMuteIntent,
                    call.dialerIsMuted,
                    call.dialerSpeakerIntent,
                    call.dialerIsSpeaker,
                    audio.copy(routeKind = effectiveRoute),
                )
            } else {
                emptyList()
            }

        return IslandContent(
            key = if (call.incoming) RINGING_KEY else "call:${call.sbnKey}",
            source = IslandSourceType.CALLS,
            priority = if (call.incoming) IslandPriority.INCOMING_CALL else IslandPriority.ONGOING_CALL,
            title = call.title,
            subtitle = subtitle,
            icon = context.appIcon(call.packageName),
            iconIsMonochrome = false,
            badge = if (!call.incoming) audioRouteIcon(effectiveRoute) else null,
            badgeIsMonochrome = !call.incoming,
            chronometerBase =
                if (call.showsChronometer) {
                    SystemClock.elapsedRealtime() + (call.whenMs - System.currentTimeMillis())
                } else {
                    null
                },
            actions = call.baseActions + controls,
            onTap = call.contentIntent?.let { intent -> { intent.sendSafely() } },
            opensFully = call.incoming,
            longRunning = !call.incoming,
            animation = if (call.incoming) IslandAnimation.None else IslandAnimation.Pulse,
        )
    }

    private fun buildOngoingControls(
        muteIntent: PendingIntent?,
        dialerIsMuted: Boolean?,
        speakerIntent: PendingIntent?,
        dialerIsSpeaker: Boolean?,
        audio: CallAudioState,
    ): List<IslandAction> {
        val out = mutableListOf<IslandAction>()
        val muted = dialerIsMuted ?: audio.isMuted
        out +=
            IslandAction(
                label =
                    context.getString(
                        if (muted) R.string.dynamic_island_call_unmute
                        else R.string.dynamic_island_call_mute
                    ),
                icon =
                    context.getDrawable(
                        if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic_expressive
                    ),
                style = IslandActionStyle.Neutral,
                collapseOnClick = false,
            ) {
                if (muteIntent != null) {
                    muteIntent.sendSafely()
                } else {
                    audioManager?.let { am ->
                        am.isMicrophoneMute = !am.isMicrophoneMute
                        refreshAudioState()
                    }
                }
            }

        val routeKind = resolveRouteKind(audio, dialerIsSpeaker)
        val routeLabel =
            audioRouteLabel(
                routeKind,
                if (routeKind == CallRouteKind.BLUETOOTH) audio.deviceName else null,
            )
        out +=
            IslandAction(
                label = routeLabel,
                icon = audioRouteIcon(routeKind),
                style = IslandActionStyle.Neutral,
                collapseOnClick = false,
            ) {
                cycleAudioRoute(speakerIntent)
            }
        return out
    }

    private fun resolveRouteKind(audio: CallAudioState, dialerIsSpeaker: Boolean?): CallRouteKind {
        // Trust live AudioManager route for Bluetooth / Headset / Speaker; fall back to Gdialer extra
        if (audio.routeKind == CallRouteKind.BLUETOOTH || audio.routeKind == CallRouteKind.HEADSET) {
            return audio.routeKind
        }
        if (dialerIsSpeaker != null) {
            return if (dialerIsSpeaker) CallRouteKind.SPEAKER else CallRouteKind.EARPIECE
        }
        return audio.routeKind
    }

    private fun cycleAudioRoute(dialerSpeakerIntent: PendingIntent?) {
        val am = audioManager
        if (am == null) {
            dialerSpeakerIntent?.sendSafely()
            return
        }
        val available = am.availableCommunicationDevices
        // Build ordered unique route candidates: Earpiece, Speaker, Bluetooth, Headset
        val ordered = mutableListOf<Pair<CallRouteKind, AudioDeviceInfo>>()
        val seenKinds = mutableSetOf<CallRouteKind>()
        val preferredOrder =
            listOf(
                CallRouteKind.EARPIECE,
                CallRouteKind.SPEAKER,
                CallRouteKind.BLUETOOTH,
                CallRouteKind.HEADSET,
            )
        for (kind in preferredOrder) {
            val match = available.firstOrNull { deviceKind(it) == kind }
            if (match != null && seenKinds.add(kind)) {
                ordered += kind to match
            }
        }

        // If only Earpiece & Speaker exist and Gdialer gave us its direct speaker toggle, use it so
        // Telecom InCallService stays 100% synced.
        if (dialerSpeakerIntent != null &&
            ordered.all { it.first == CallRouteKind.EARPIECE || it.first == CallRouteKind.SPEAKER }
        ) {
            dialerSpeakerIntent.sendSafely()
            return
        }

        if (ordered.size < 2) {
            dialerSpeakerIntent?.sendSafely()
            return
        }

        val currentKind = audioState.value.routeKind
        val curIdx = ordered.indexOfFirst { it.first == currentKind }
        val next = ordered[(curIdx + 1) % ordered.size]
        val ok =
            try {
                am.setCommunicationDevice(next.second)
            } catch (e: Exception) {
                Log.w("DynamicIsland", "Failed to switch call audio route", e)
                false
            }
        if (ok) {
            refreshAudioState()
        } else {
            dialerSpeakerIntent?.sendSafely()
        }
    }

    private fun refreshAudioState() {
        audioState.value = readAudioState()
    }

    private fun readAudioState(): CallAudioState {
        val am = audioManager ?: return CallAudioState()
        val dev = am.communicationDevice
        val kind = if (dev != null) deviceKind(dev) else CallRouteKind.EARPIECE
        val name =
            dev?.productName?.toString()?.trim()?.takeIf {
                it.isNotEmpty() && kind == CallRouteKind.BLUETOOTH
            }
        return CallAudioState(
            routeKind = kind,
            deviceName = name,
            isMuted = am.isMicrophoneMute,
        )
    }

    private fun deviceKind(device: AudioDeviceInfo): CallRouteKind =
        when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> CallRouteKind.SPEAKER
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HEARING_AID -> CallRouteKind.BLUETOOTH
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE -> CallRouteKind.HEADSET
            else -> CallRouteKind.EARPIECE
        }

    private fun audioRouteIcon(kind: CallRouteKind): Drawable? =
        context.getDrawable(
            when (kind) {
                CallRouteKind.SPEAKER -> R.drawable.ic_speaker_on
                CallRouteKind.BLUETOOTH -> R.drawable.ic_bluetooth_connected
                CallRouteKind.HEADSET -> R.drawable.ic_headset_mic
                CallRouteKind.EARPIECE -> R.drawable.ic_phone_expressive
            }
        )

    private fun audioRouteLabel(kind: CallRouteKind, deviceName: String?): String =
        when (kind) {
            CallRouteKind.SPEAKER -> context.getString(R.string.dynamic_island_call_speaker)
            CallRouteKind.BLUETOOTH ->
                deviceName?.takeIf { it.length <= 14 }
                    ?: context.getString(R.string.dynamic_island_call_bluetooth)
            CallRouteKind.HEADSET -> context.getString(R.string.dynamic_island_call_headset)
            CallRouteKind.EARPIECE -> context.getString(R.string.dynamic_island_call_earpiece)
        }

    private fun actionIcon(style: IslandActionStyle, action: Notification.Action): Drawable? =
        when (style) {
            IslandActionStyle.Positive -> context.getDrawable(com.android.internal.R.drawable.ic_call_answer)
            IslandActionStyle.Negative -> context.getDrawable(com.android.internal.R.drawable.ic_call_decline)
            IslandActionStyle.Neutral -> action.getIcon()?.loadDrawable(context)
        }

    private companion object {
        const val RINGING_KEY = "call:ringing"
    }
}

internal fun PendingIntent.sendSafely() {
    try {
        send()
    } catch (e: PendingIntent.CanceledException) {
        Log.w("DynamicIsland", "Pending intent was cancelled", e)
    }
}
