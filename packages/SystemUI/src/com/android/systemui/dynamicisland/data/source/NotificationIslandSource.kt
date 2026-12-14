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

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.ext.settings.ExtSettings
import android.os.PersistableBundle
import android.os.UserHandle
import android.provider.Settings
import com.android.internal.notification.SystemNotificationChannels
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.SystemClock
import android.util.Log
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandActionStyle
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.statusbar.NotificationListener
import com.android.systemui.statusbar.NotificationListener.NotificationHandler
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Notifications that deserve the island: running timers, the stopwatch and alarms, and promoted
 * ongoing notifications such as navigation. Calls and media have their own sources.
 */
@SysUISingleton
class NotificationIslandSource
@Inject
constructor(
    private val context: Context,
    notificationListener: NotificationListener,
    @Application private val scope: CoroutineScope,
) : IslandSource {

    /** The content and how long it stays (0: as long as the notification is there). */
    private class Parsed(val content: IslandContent, val lifetimeMs: Long = 0)

    /** Short-lived contents (a code, a reminder) take themselves away after a while. */
    private val lifetimes = mutableMapOf<String, Job>()

    private fun put(key: String, parsed: Parsed?) {
        // Called from the notification listener and from the timers below
        synchronized(lifetimes) {
            lifetimes.remove(key)?.cancel()
            if (parsed == null) {
                active.value = active.value - key
                return
            }
            active.value = active.value + (key to parsed.content)
            if (parsed.lifetimeMs > 0) {
                lifetimes[key] =
                    scope.launch {
                        delay(parsed.lifetimeMs)
                        synchronized(lifetimes) {
                            active.value = active.value - key
                            lifetimes.remove(key)
                        }
                    }
            }
        }
    }

    private val active = MutableStateFlow<Map<String, IslandContent>>(emptyMap())

    override val content: Flow<List<IslandContent>> = active.map { it.values.toList() }

    init {
        notificationListener.addNotificationHandler(
            object : NotificationHandler {
                override fun onNotificationPosted(sbn: StatusBarNotification, map: RankingMap) {
                    if (isOtherSystemClonerSpace(sbn)) {
                        maybeBridgeCrossSpaceNotification(sbn)
                        return
                    }
                    val parsed =
                        try {
                            toContent(sbn)
                        } catch (e: Exception) {
                            Log.e(TAG, "Unable to read the notification ${sbn.key}", e)
                            null
                        }
                    put(sbn.key, parsed)
                }

                override fun onNotificationRemoved(sbn: StatusBarNotification, map: RankingMap) {
                    put(sbn.key, null)
                }

                override fun onNotificationRemoved(
                    sbn: StatusBarNotification,
                    map: RankingMap,
                    reason: Int,
                ) {
                    put(sbn.key, null)
                }

                override fun onNotificationRankingUpdate(map: RankingMap) {}

                override fun onNotificationsInitialized() {}
            }
        )
    }

    /** Returns true when [sbn] belongs to the opposite Main/Clone space of the foreground user. */
    private fun isOtherSystemClonerSpace(sbn: StatusBarNotification): Boolean {
        val cloneUserId =
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.SYSTEM_CLONE_USER_ID,
                UserHandle.USER_NULL,
            )
        if (cloneUserId <= UserHandle.USER_SYSTEM) return false
        val currentUser = ActivityManager.getCurrentUser()
        val notifUser = sbn.user.identifier
        if (notifUser == UserHandle.USER_ALL || notifUser == currentUser) return false
        return (currentUser == UserHandle.USER_SYSTEM && notifUser == cloneUserId) ||
            (currentUser == cloneUserId && notifUser == UserHandle.USER_SYSTEM)
    }

    /**
     * Posts a privacy-safe placeholder notification in the foreground space when cross-space
     * notification bridging is enabled, without revealing the app name or message text.
     */
    private fun maybeBridgeCrossSpaceNotification(sbn: StatusBarNotification) {
        if (sbn.isOngoing || sbn.packageName == context.packageName) return
        val enabled =
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.SYSTEM_CLONE_BRIDGE_NOTIFICATIONS,
                0,
            ) != 0
        if (!enabled) return
        val currentUser = ActivityManager.getCurrentUser()
        val fromMain = sbn.user.identifier == UserHandle.USER_SYSTEM
        try {
            val userContext = context.createContextAsUser(UserHandle.of(currentUser), 0)
            val nm = userContext.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(BRIDGE_CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        BRIDGE_CHANNEL_ID,
                        context.getString(R.string.system_cloner_bridge_channel),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                )
            }
            val text =
                context.getString(
                    if (fromMain) R.string.system_cloner_bridge_from_main
                    else R.string.system_cloner_bridge_from_clone
                )
            val notif =
                Notification.Builder(userContext, BRIDGE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_device_switch)
                    .setContentTitle(context.getString(R.string.system_cloner_bridge_title))
                    .setContentText(text)
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                    .build()
            nm.notify(BRIDGE_NOTIF_ID, notif)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to bridge System Cloner notification", e)
        }
    }

    /** The kind of island content this notification becomes, or null if the island ignores it. */
    fun islandTypeOf(sbn: StatusBarNotification): IslandSourceType? =
        try {
            toContent(sbn)?.content?.source
        } catch (e: Exception) {
            null
        }

    private fun toContent(sbn: StatusBarNotification): Parsed? {
        val n = sbn.notification
        if (n.category == Notification.CATEGORY_CALL ||
            n.category == Notification.CATEGORY_TRANSPORT ||
            n.isMediaNotification
        ) {
            return null
        }
        val pkg = sbn.packageName
        val channelId = n.channelId.orEmpty()
        val extras = n.extras
        val showsChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val countsDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progressValue = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val type: IslandSourceType
        val priority: Int
        var lifetime = 0L
        var longRunning = false
        var dueAt: Long? = null
        var transientMs = 0L
        var codeText: String? = null
        var ignoreSourceSwitch = false
        var customShortLabel: String? = null
        var customAnimation: IslandAnimation? = null
        var customAccentColor: Int? = null
        var isRecorder = false
        var isUpdateReboot = false
        when {
            // Grecorder live voice & VoIP call recording
            pkg == PKG_GRECORDER && sbn.isOngoing && channelId == CHANNEL_GRECORDER_RECORDING -> {
                if (!ExtSettings.DYNAMIC_ISLAND_RECORDER.get(context)) return null
                type = IslandSourceType.PRIVACY_RECORDING
                priority = IslandPriority.VOICE_RECORDING
                longRunning = true
                ignoreSourceSwitch = true
                isRecorder = true
                val titleText = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val bodyText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                val paused = titleText.startsWith("Paused", ignoreCase = true)
                customShortLabel =
                    if (paused) context.getString(R.string.dynamic_island_recorder_paused)
                    else TIME_TEXT_IN_SUBTITLE.find(bodyText)?.value
                customAnimation = if (paused) IslandAnimation.None else IslandAnimation.RecordingDot
                customAccentColor = if (paused) COLOR_AMBER else COLOR_RECORDING
            }
            // OS Updater & GraphiumOS AppStore progress, reboot-ready, and available alerts
            pkg == PKG_UPDATER || pkg == PKG_APPSTORE -> {
                if (!ExtSettings.DYNAMIC_ISLAND_UPDATES.get(context)) return null
                when {
                    sbn.isOngoing &&
                        (channelId == CHANNEL_UPDATER_PROGRESS ||
                            channelId == CHANNEL_APPSTORE_DOWNLOAD ||
                            max > 0 ||
                            indeterminate) -> {
                        type = IslandSourceType.CONNECTIVITY
                        priority = IslandPriority.UPDATE
                        longRunning = true
                        ignoreSourceSwitch = true
                        customAccentColor = COLOR_UPDATE
                        if (max <= 0 || indeterminate) {
                            customAnimation = IslandAnimation.SignalWave
                        }
                    }
                    pkg == PKG_UPDATER && channelId == CHANNEL_UPDATER_REBOOT -> {
                        type = IslandSourceType.CONNECTIVITY
                        priority = IslandPriority.UPDATE
                        longRunning = true
                        ignoreSourceSwitch = true
                        isUpdateReboot = true
                        customShortLabel = context.getString(R.string.dynamic_island_update_ready)
                        customAccentColor = COLOR_UPDATE_READY
                        customAnimation = IslandAnimation.CheckBurst
                    }
                    !sbn.isOngoing && channelId in UPDATE_ALERT_CHANNELS -> {
                        type = IslandSourceType.CONNECTIVITY
                        priority = IslandPriority.UPDATE
                        lifetime = QUEUE_LIFETIME_MS
                        transientMs = 7_000L
                        ignoreSourceSwitch = true
                        customAccentColor = COLOR_UPDATE
                        customAnimation = IslandAnimation.CheckBurst
                    }
                    else -> return null
                }
            }
            // Firewall, Missing Special Permission (Network/Sensors), and Exploit Protection blocks
            !sbn.isOngoing &&
                ((pkg == "android" &&
                    (channelId == SystemNotificationChannels.MISSING_PERMISSION ||
                        channelId == SystemNotificationChannels.EXPLOIT_PROTECTION)) ||
                    pkg == PKG_FIREWALL) -> {
                if (!ExtSettings.DYNAMIC_ISLAND_FIREWALL.get(context)) return null
                type = IslandSourceType.CONNECTIVITY
                priority = IslandPriority.FIREWALL
                lifetime = QUEUE_LIFETIME_MS
                transientMs = 6_000L
                ignoreSourceSwitch = true
                customShortLabel = context.getString(R.string.dynamic_island_firewall_short)
                customAnimation = IslandAnimation.ShieldPulse
                customAccentColor =
                    if (channelId == SystemNotificationChannels.EXPLOIT_PROTECTION) COLOR_RECORDING
                    else COLOR_AMBER
            }
            sbn.isOngoing &&
                (n.category == Notification.CATEGORY_ALARM ||
                    n.category == Notification.CATEGORY_STOPWATCH ||
                    (showsChronometer && countsDown) ||
                    // A timer that writes its time into the text ("04:47") every second
                    (n.category == Notification.CATEGORY_PROGRESS && max == 0 &&
                        TIME_TEXT.matches(
                            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                        ))) -> {
                type = IslandSourceType.TIMER_ALARM
                priority = IslandPriority.ALARM_OR_TIMER
                // A running timer is due: it shows more often as the end comes close. A ringing
                // alarm or timer and a stopwatch show all the time.
                dueAt =
                    when {
                        n.category == Notification.CATEGORY_ALARM ||
                            n.category == Notification.CATEGORY_STOPWATCH -> null
                        showsChronometer && countsDown ->
                            SystemClock.elapsedRealtime() + (n.`when` - System.currentTimeMillis())
                        else -> timeTextMs(extras.getCharSequence(Notification.EXTRA_TEXT))
                            ?.let { SystemClock.elapsedRealtime() + it }
                    }
            }
            n.flags and Notification.FLAG_PROMOTED_ONGOING != 0 ||
                (sbn.isOngoing && n.category == Notification.CATEGORY_NAVIGATION) -> {
                type = IslandSourceType.NOTIFICATIONS
                priority = IslandPriority.NAVIGATION
            }
            // Downloads, uploads, transfers, installs, updates and syncs: an ongoing notification
            // with a progress bar. The buttons are the ones the app gave it (pause, cancel).
            sbn.isOngoing && max > 0 && !indeterminate || sbn.isOngoing && indeterminate &&
                n.category == Notification.CATEGORY_PROGRESS -> {
                type = IslandSourceType.NOTIFICATIONS
                priority = IslandPriority.DOWNLOAD
                // a download or an install runs for a while: the narrow island with a ring
                longRunning = true
            }
            // A workout that is running
            sbn.isOngoing && n.category == CATEGORY_WORKOUT -> {
                type = IslandSourceType.NOTIFICATIONS
                priority = IslandPriority.WORKOUT
            }
            // An alert (weather, emergency) that is not a ringing alarm clock
            !sbn.isOngoing && n.category == Notification.CATEGORY_ALARM -> {
                type = IslandSourceType.TIMER_ALARM
                priority = IslandPriority.ALERT
                lifetime = QUEUE_LIFETIME_MS
                transientMs = 8_000L
            }
            // A calendar event or reminder that has just come up
            !sbn.isOngoing &&
                (n.category == Notification.CATEGORY_EVENT ||
                    n.category == Notification.CATEGORY_REMINDER) -> {
                // Under the notifications switch, so an event title stays off a locked lock screen
                type = IslandSourceType.NOTIFICATIONS
                priority = IslandPriority.EVENT
                lifetime = QUEUE_LIFETIME_MS
                transientMs = 6_000L
            }
            // A one-time code in a message: for a short while, with a button to copy it
            !sbn.isOngoing && findCode(extras).also { codeText = it } != null -> {
                type = IslandSourceType.NOTIFICATIONS
                priority = IslandPriority.CODE
                lifetime = QUEUE_LIFETIME_MS
                transientMs = 15_000L
            }
            else -> return null
        }
        val smallIcon = n.smallIcon?.loadDrawable(context)
        val title =
            extras.getCharSequence(Notification.EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                ?: context.appLabel(pkg)
        val code = codeText
        val navigationIcon =
            if (n.category == Notification.CATEGORY_NAVIGATION) n.getLargeIcon()?.loadDrawable(context) else null
        val content = IslandContent(
            key = sbn.key,
            source = type,
            priority = priority,
            title = if (code != null) context.getString(R.string.dynamic_island_code_received) else title,
            shortLabel =
                when {
                    customShortLabel != null -> customShortLabel
                    code != null -> context.getString(R.string.dynamic_island_code_short)
                    max > 0 && !indeterminate -> "${(progressValue * 100L / max).toInt().coerceIn(0, 100)}%"
                    else -> null
                },
            subtitle = if (code != null) code else
                if (max > 0 && !indeterminate) {
                    // "42%" first, then what the app says (the file name, the speed)
                    val percent = (progressValue * 100L / max).toInt().coerceIn(0, 100)
                    val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
                    if (text != null) "$percent% · $text" else "$percent%"
                } else {
                    extras.getCharSequence(Notification.EXTRA_TEXT)
                },
            progress =
                if (max > 0 && !indeterminate) (progressValue.toFloat() / max).coerceIn(0f, 1f) else null,
            // Navigation shows its turn arrow (the large icon) instead of the app's small icon
            icon = navigationIcon ?: smallIcon ?: context.appIcon(pkg),
            iconIsMonochrome = navigationIcon == null && smallIcon != null,
            chronometerBase =
                if (showsChronometer) {
                    SystemClock.elapsedRealtime() + (n.`when` - System.currentTimeMillis())
                } else {
                    null
                },
            countDown = countsDown,
            ignoreSourceSwitch = ignoreSourceSwitch,
            accentColor = customAccentColor,
            animation = customAnimation ?: if (code != null) IslandAnimation.CheckBurst else IslandAnimation.None,
            actions =
                if (code != null) {
                    listOf(
                        IslandAction(context.getString(R.string.dynamic_island_code_copy), null) {
                            copySensitive(code)
                        }
                    )
                } else {
                    n.actions.orEmpty().take(3).mapNotNull { action ->
                        val intent = action.actionIntent ?: return@mapNotNull null
                        val actionStyle =
                            when {
                                isRecorder && action.title?.toString().equals("Stop", ignoreCase = true) ->
                                    IslandActionStyle.Negative
                                isUpdateReboot -> IslandActionStyle.Positive
                                else -> IslandActionStyle.Neutral
                            }
                        IslandAction(
                            label = action.title,
                            icon = action.getIcon()?.loadDrawable(context),
                            style = actionStyle,
                            collapseOnClick = !(isRecorder && actionStyle != IslandActionStyle.Negative),
                        ) {
                            intent.sendSafely()
                        }
                    }
                },
            onTap = n.contentIntent?.let { intent -> { intent.sendSafely() } },
        )
        val timed =
            content.copy(
                longRunning = longRunning,
                dueAt = dueAt,
                transientMs = transientMs,
                // a timer counts down to its end
                chronometerBase = if (dueAt != null) dueAt else content.chronometerBase,
                countDown = if (dueAt != null) true else content.countDown,
            )
        return Parsed(timed, lifetime)
    }

    /** "04:47" or "1:02:03" as milliseconds, or null. */
    private fun timeTextMs(text: CharSequence?): Long? {
        val t = text?.toString()?.trim() ?: return null
        if (!TIME_TEXT.matches(t)) return null
        val parts = t.split(":").map { it.toLongOrNull() ?: return null }
        val seconds = parts.fold(0L) { total, part -> total * 60 + part }
        return seconds * 1000
    }

    /** A 4 to 8 digit code in a message that says it is a code, or null. */
    private fun findCode(extras: android.os.Bundle): String? {
        val text =
            listOfNotNull(
                    extras.getCharSequence(Notification.EXTRA_TEXT),
                    extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
                )
                .joinToString(" ")
        if (text.isBlank() || !CODE_WORDS.containsMatchIn(text)) return null
        return CODE.find(text)?.value
    }

    /** Copies the code and marks it sensitive, so it is not shown in the clipboard preview. */
    private fun copySensitive(code: String) {
        val clip = ClipData.newPlainText("code", code)
        clip.description.extras =
            PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
    }

    private companion object {
        const val TAG = "IslandNotifications"
        // short events stay this long at most, so they can wait their turn in the queue
        const val QUEUE_LIFETIME_MS = 60_000L
        val TIME_TEXT = Regex("\\s*\\d{1,2}:\\d{2}(:\\d{2})?\\s*")
        val TIME_TEXT_IN_SUBTITLE = Regex("\\b\\d{1,2}:\\d{2}(:\\d{2})?\\b")
        // Notification.CATEGORY_WORKOUT is not in every SDK; this is its value
        const val CATEGORY_WORKOUT = "workout"
        val CODE_WORDS = Regex("(?i)\\b(code|otp|verification|verify|one[- ]time|passcode|password|pin)\\b")
        // not part of a longer number or a decimal, but a full stop after the code is fine
        val CODE = Regex("(?<!\\d)(?<!\\d\\.)\\d{4,8}(?!\\d)(?!\\.\\d)")
        const val BRIDGE_CHANNEL_ID = "system_cloner_bridge"
        const val BRIDGE_NOTIF_ID = 0x5C1001
        const val PKG_GRECORDER = "com.graphium.recorder"
        const val CHANNEL_GRECORDER_RECORDING = "grecorder_active_recording"
        const val PKG_UPDATER = "app.seamlessupdate.client"
        const val PKG_APPSTORE = "app.grapheneos.apps"
        const val PKG_FIREWALL = "com.graphium.firewall"
        const val CHANNEL_UPDATER_PROGRESS = "progress"
        const val CHANNEL_UPDATER_REBOOT = "updates2"
        const val CHANNEL_APPSTORE_DOWNLOAD = "backgroundTask"
        val UPDATE_ALERT_CHANNELS =
            setOf(
                "update_available",
                "auto_update_job_updates_available",
                "auto_update_job_updated_pkgs",
                "auto_update_job_confirmation_required",
                "confirmation_required",
            )
        const val COLOR_RECORDING = 0xFFFF3B30.toInt()
        const val COLOR_AMBER = 0xFFFF9F0A.toInt()
        const val COLOR_UPDATE = 0xFF0A84FF.toInt()
        const val COLOR_UPDATE_READY = 0xFF34C759.toInt()
    }
}
