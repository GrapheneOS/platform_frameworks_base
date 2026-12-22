package com.android.systemui.cocoon.events.data.source

import android.app.Notification
import android.app.Person
import android.content.Context
import com.android.systemui.res.R
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import com.android.systemui.cocoon.events.model.CocoonEvent
import com.android.systemui.cocoon.events.model.CocoonEventOwner
import com.android.systemui.cocoon.events.model.RecordingState
import com.android.systemui.cocoon.events.shared.CallNotificationInfo
import com.android.systemui.cocoon.events.shared.isSportsNotification
import com.android.systemui.dagger.qualifiers.Application
import android.service.notification.NotificationListenerService.RankingMap
import com.android.systemui.statusbar.NotificationListener
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

open class NotificationCocoonManager
@Inject
constructor(
    private val notificationListener: NotificationListener,
    @Application private val context: Context,
    @Application private val applicationScope: CoroutineScope,
) {
    companion object {
        private const val TAG = "NotificationCocoonManager"

        private val CLOCK_PACKAGES =
            setOf("com.graphium.clock", "com.google.android.deskclock", "com.android.deskclock")
        private val ALARM_PACKAGES =
            setOf("com.graphium.clock", "com.google.android.deskclock", "com.android.deskclock")

        private val SCORE_PATTERN =
            Regex("""(.+?)\s+(\d+)\s*[-–—:]\s*(\d+)\s+(.+)""")
        private val VS_PATTERN =
            Regex("""(.+?)\s+(?:vs\.?|v\.?|at)\s+(.+)""", RegexOption.IGNORE_CASE)

        private const val NOW_PLAYING_PACKAGE = "com.google.android.as"
        private const val NOW_PLAYING_CHANNEL = "ambientmusic"

        private val RECORDER_PACKAGES =
            setOf(
                "com.graphium.recorder",
                "com.google.android.apps.recorder",
                "com.android.soundrecorder",
            )

        private val SUPPRESSED_PACKAGES: Set<String> = buildSet {
            addAll(CLOCK_PACKAGES)
            addAll(ALARM_PACKAGES)
            addAll(RECORDER_PACKAGES)
        }
    }

    private val _timerEvent = MutableStateFlow<CocoonEvent.Timer?>(null)
    val timerEvent: StateFlow<CocoonEvent.Timer?> = _timerEvent.asStateFlow()

    private val _stopwatchEvent = MutableStateFlow<CocoonEvent.Stopwatch?>(null)
    val stopwatchEvent: StateFlow<CocoonEvent.Stopwatch?> = _stopwatchEvent.asStateFlow()

    private val _alarmEvent = MutableStateFlow<CocoonEvent.Alarm?>(null)
    val alarmEvent: StateFlow<CocoonEvent.Alarm?> = _alarmEvent.asStateFlow()

    private val _notificationEvents = MutableStateFlow<List<CocoonEvent.Notification>>(emptyList())
    val notificationEvents: StateFlow<List<CocoonEvent.Notification>> =
        _notificationEvents.asStateFlow()

    private val _audioRecordingEvent = MutableStateFlow<CocoonEvent.AudioRecording?>(null)
    val audioRecordingEvent: StateFlow<CocoonEvent.AudioRecording?> =
        _audioRecordingEvent.asStateFlow()

    private val _promotedOngoingEvents =
        MutableStateFlow<List<CocoonEvent.PromotedOngoing>>(emptyList())
    val promotedOngoingEvents: StateFlow<List<CocoonEvent.PromotedOngoing>> =
        _promotedOngoingEvents.asStateFlow()

    private val _sportsEvents = MutableStateFlow<List<CocoonEvent.Sports>>(emptyList())
    val sportsEvents: StateFlow<List<CocoonEvent.Sports>> = _sportsEvents.asStateFlow()

    private val _nowPlayingEvent = MutableStateFlow<CocoonEvent.NowPlaying?>(null)
    val nowPlayingEvent: StateFlow<CocoonEvent.NowPlaying?> = _nowPlayingEvent.asStateFlow()

    private val _callEvents = MutableStateFlow<List<CocoonEvent.Call>>(emptyList())
    val callEvents: StateFlow<List<CocoonEvent.Call>> = _callEvents.asStateFlow()

    /** Optional consumer policy; the Cocoon session keeps the original behavior. */
    var acceptNotification: (StatusBarNotification) -> Boolean = { true }
    /** FeaturePods keeps already-visible cards current without treating updates as new alerts. */
    var updateVisibleNotifications: Boolean = false

    @Volatile var disabledTypes: Set<String> = emptySet()

    private var recorderPackage: String? = null

    private var recorderNotifKey: String? = null

    private var pauseStartMs: Long = 0L

    private var accumulatedPauseMs: Long = 0L

    val notificationFlow = MutableSharedFlow<CocoonEvent.Notification>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val activeNotifications = mutableMapOf<String, StatusBarNotification>()

    var activeMediaPackageProvider: (() -> String?)? = null

    private val seenNotificationKeys = mutableSetOf<String>()
    private val seenMessagingTimestamps = mutableMapOf<String, Long>()

    var onTimerEvent: ((CocoonEvent.Timer) -> Unit)? = null
    var onAlarmEvent: ((CocoonEvent.Alarm) -> Unit)? = null
    var onNotificationPosted: ((CocoonEvent.Notification) -> Unit)? = null
    var onNotificationRemoved: ((String) -> Unit)? = null

    @Volatile private var listening = false
    @Volatile private var timerJob: Job? = null

    private var timerNotificationKey: String? = null
    private var timerOriginalDurationMs: Long = 0L
    private var stopwatchNotificationKey: String? = null

    private var handlerAdded = false

    private val notificationHandler =
        object : NotificationListener.NotificationHandler {
            override fun onNotificationRemoved(
                sbn: StatusBarNotification,
                rankingMap: RankingMap,
                reason: Int,
            ) = onNotificationRemoved(sbn, rankingMap)

            override fun onNotificationRankingUpdate(rankingMap: RankingMap) {}

            override fun onNotificationsInitialized() {}

            override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap) {
                if (!listening) return
                activeNotifications.remove(sbn.key)
                seenNotificationKeys.remove(sbn.key)
                seenMessagingTimestamps.remove(sbn.key)

                if (sbn.key == timerNotificationKey) {
                    timerNotificationKey = null
                    timerJob?.cancel()
                    timerJob = null
                    _timerEvent.value = null
                }
                if (sbn.key == stopwatchNotificationKey) {
                    stopwatchNotificationKey = null
                    _stopwatchEvent.value = null
                }

                if (sbn.key == recorderNotifKey) {
                    recorderNotifKey = null
                    val currentState = _audioRecordingEvent.value?.state
                    if (currentState == RecordingState.SAVED) {
                        recorderPackage = null
                        _audioRecordingEvent.value = null
                        pauseStartMs = 0L
                        accumulatedPauseMs = 0L
                    }
                }

                _callEvents.value =
                    _callEvents.value.filter { it.sbn.key != sbn.key }

                _promotedOngoingEvents.value =
                    _promotedOngoingEvents.value.filter { it.sbn.key != sbn.key }

                _sportsEvents.value =
                    _sportsEvents.value.filter { it.key != sbn.key }

                if (_nowPlayingEvent.value?.key == sbn.key) {
                    _nowPlayingEvent.value = null
                }

                _notificationEvents.value =
                    _notificationEvents.value.filter { it.sbn.key != sbn.key }

                onNotificationRemoved?.invoke(sbn.key)
            }

            override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
                if (!listening) return
                if (!acceptNotification(sbn)) return
                val pkg = sbn.packageName ?: return
                val extras = sbn.notification?.extras ?: return

                if (sbn.isOngoing) {
                    activeNotifications.remove(sbn.key)
                    seenNotificationKeys.remove(sbn.key)
                    seenMessagingTimestamps.remove(sbn.key)
                    _notificationEvents.value = _notificationEvents.value.filter {
                        it.sbn.key != sbn.key
                    }
                }

                if (pkg in CLOCK_PACKAGES) {
                    val channelId = sbn.notification?.channelId?.lowercase() ?: ""
                    val actionLabels =
                        sbn.notification?.actions?.map { it.title?.toString()?.lowercase() ?: "" }
                            ?: emptyList()
                    val actionIntents =
                        sbn.notification?.actions?.map { actionIntentString(it) ?: "" }
                            ?: emptyList()
                    val hasStopwatchIntent = actionIntents.any {
                        it == DeskClockActions.START_STOPWATCH ||
                            it == DeskClockActions.PAUSE_STOPWATCH ||
                            it == DeskClockActions.RESET_STOPWATCH ||
                            it == DeskClockActions.LAP_STOPWATCH ||
                            it == DeskClockActions.SHOW_STOPWATCH
                    }
                    val hasTimerIntent = actionIntents.any {
                        it == DeskClockActions.START_TIMER ||
                            it == DeskClockActions.PAUSE_TIMER ||
                            it == DeskClockActions.RESET_TIMER ||
                            it == DeskClockActions.ADD_MINUTE_TIMER ||
                            it == DeskClockActions.SHOW_TIMER
                    }
                    val hasLap = actionLabels.any { it.contains("lap") }
                    val isCountDown = extras.getBoolean("android.chronometerCountDown", false)

                    val isStopwatch = hasStopwatchIntent || channelId.contains("stopwatch") || hasLap
                    val isTimer = !isStopwatch && (
                        hasTimerIntent ||
                            channelId.contains("timer") ||
                            channelId.contains("firing") ||
                            isCountDown ||
                            actionLabels.any { it.contains("+1") || it.contains("add") }
                    )

                    if (isStopwatch && "stopwatch" !in disabledTypes) {
                        handleStopwatch(sbn, extras, actionLabels, actionIntents)
                        return
                    }
                    if (isTimer && "timer" !in disabledTypes) {
                        handleTimer(sbn, extras, actionLabels, actionIntents)
                        return
                    }
                    if (isStopwatch || isTimer) return
                }

                val isAlarmCategory = sbn.notification?.category == Notification.CATEGORY_ALARM
                if ((isAlarmCategory || pkg in ALARM_PACKAGES) && sbn.isOngoing) {
                    if ("alarm" !in disabledTypes) handleAlarm(sbn, extras)
                    return
                }

                val callInfo = CallNotificationInfo.from(sbn)
                if (callInfo != null && "call" !in disabledTypes) {
                    handleCallNotification(sbn, extras, callInfo)
                    return
                }
                clearCall(sbn.key)

                val allActions = sbn.notification?.actions ?: emptyArray()
                val isMedia = sbn.notification?.category == Notification.CATEGORY_TRANSPORT ||
                    sbn.notification?.extras?.containsKey(
                        Notification.EXTRA_MEDIA_SESSION
                    ) == true
                if (sbn.isOngoing && !isMedia && "audio_recording" !in disabledTypes) {
                    val actionIntentMap = allActions.associateWith { actionIntentString(it) }
                    val iconResMap = allActions.associateWith { actionIconResName(it, pkg)?.lowercase() }
                    val recActions = allActions.filter { a ->
                        val intent = actionIntentMap[a]
                        val icon = iconResMap[a] ?: ""
                        when {
                            intent == "STOP" || intent == "PAUSE" || intent == "RESUME" -> true
                            icon.matchesMaterial(MaterialIconSet.Stop) -> true
                            icon.matchesMaterial(MaterialIconSet.Pause) -> true
                            icon.matchesMaterial(MaterialIconSet.Play) -> true
                            else -> {
                                val lbl = a.title?.toString()?.lowercase() ?: ""
                                lbl.contains("stop") || lbl.contains("pause") || lbl.contains("resume")
                            }
                        }
                    }
                    val hasStop = recActions.any { a ->
                        actionIntentMap[a] == "STOP" ||
                            (iconResMap[a] ?: "").matchesMaterial(MaterialIconSet.Stop) ||
                            (a.title?.toString()?.lowercase() ?: "").contains("stop")
                    }
                    if (hasStop && recActions.size >= 2) {
                        val hasResumeAction = recActions.any { actionIntentMap[it] == "RESUME" }
                        val hasPauseAction = recActions.any { actionIntentMap[it] == "PAUSE" }
                        val isPaused = when {
                            hasResumeAction -> true
                            hasPauseAction -> false
                            else -> recActions.any { a ->
                                (iconResMap[a] ?: "").matchesMaterial(MaterialIconSet.Play) ||
                                    (a.title?.toString()?.lowercase() ?: "").contains("resume")
                            }
                        }
                        val notifActions =
                            recActions.mapNotNull { a ->
                                a.title?.let {
                                    CocoonEvent.NotificationAction(label = it, action = a)
                                }
                            }
                        val appName = resolveAppName(pkg)
                        val existing = _audioRecordingEvent.value
                        val now = System.currentTimeMillis()
                        val parsedElapsedMs = parseClockTextMs(extras)

                        val startTime = when {
                            parsedElapsedMs != null -> now - parsedElapsedMs
                            existing != null && existing.state != RecordingState.SAVED &&
                                recorderNotifKey == sbn.key -> existing.startTimeMs
                            sbn.notification?.extras?.getBoolean("android.showChronometer") == true ->
                                sbn.notification.`when`
                            else -> now
                        }

                        accumulatedPauseMs = 0L
                        pauseStartMs = 0L

                        recorderPackage = pkg
                        recorderNotifKey = sbn.key
                        _audioRecordingEvent.value =
                            CocoonEvent.AudioRecording(
                                owner = CocoonEventOwner(sbn),
                                appName = appName,
                                state =
                                    if (isPaused) RecordingState.PAUSED
                                    else RecordingState.RECORDING,
                                startTimeMs = startTime,
                                actions = notifActions,
                                pausedDurationMs = 0L,
                            )
                        return
                    }
                }

                if (
                    pkg == recorderPackage && _audioRecordingEvent.value != null && !sbn.isOngoing
                ) {
                    val notifActions =
                        allActions.mapNotNull { a ->
                            a.title?.let { CocoonEvent.NotificationAction(label = it, action = a) }
                        }
                    val title = extras.getString("android.title") ?: ""
                    val existing = _audioRecordingEvent.value ?: return
                    recorderNotifKey = sbn.key
                    _audioRecordingEvent.value =
                        existing.copy(
                            appName = title.ifEmpty { existing.appName },
                            state = RecordingState.SAVED,
                            actions = notifActions,
                        )
                    return
                }

                if (pkg == NOW_PLAYING_PACKAGE) {
                    val channel = sbn.notification?.channelId ?: ""
                    if (channel.contains(NOW_PLAYING_CHANNEL)) {
                        if ("now_playing" !in disabledTypes) handleNowPlaying(sbn, extras)
                        return
                    }
                }

                if (pkg in SUPPRESSED_PACKAGES) return

                if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

                if (
                    "sports" !in disabledTypes &&
                        isSportsNotification(pkg, sbn.groupKey) &&
                        handleSportsScore(sbn, extras, forceCapture = true)
                ) {
                    clearPromotedOngoing(sbn.key)
                    return
                }

                if (
                    sbn.isOngoing &&
                        (sbn.notification.category == Notification.CATEGORY_NAVIGATION ||
                            isPromotable(sbn, extras))
                ) {
                    if ("promoted_ongoing" !in disabledTypes) handlePromotedOngoing(sbn, extras, pkg)
                    return
                }

                val indeterminate = extras.getBoolean("android.progressIndeterminate", false)
                val progressRaw = extras.getInt("android.progress", -1)
                val progressMax = extras.getInt("android.progressMax", 0)
                val hasProgress =
                    indeterminate ||
                        (extras.containsKey("android.progress") &&
                            progressMax > 0 &&
                            progressRaw >= 0)

                if (sbn.isOngoing && hasProgress) {
                    if ("promoted_ongoing" !in disabledTypes) handlePromotedOngoing(sbn, extras, pkg)
                    return
                }
                if (!sbn.isOngoing || updateVisibleNotifications) {
                    _promotedOngoingEvents.value =
                        _promotedOngoingEvents.value.filter { it.sbn.key != sbn.key }
                }
                if (sbn.isOngoing) return
                if ("notification" in disabledTypes) return
                val category = sbn.notification?.category
                if (category == Notification.CATEGORY_TRANSPORT) return
                // The music card is the media player; its notification is not shown a second time.
                if (
                    extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
                        extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") == true
                ) return
                if (category == Notification.CATEGORY_SERVICE && !hasProgress) return
                if (sbn.packageName == activeMediaPackageProvider?.invoke()) return

                val groupKey = if (sbn.isGroup) sbn.groupKey else null

                val title = extras.getString("android.title")
                val text =
                    extras.getCharSequence("android.bigText")?.toString()?.takeIf {
                        it.isNotEmpty()
                    } ?: extras.getString("android.text")

                val notif = sbn.notification
                val isMessagingStyle =
                    notif != null && notif.isStyle(Notification.MessagingStyle::class.java)
                val lastMessage =
                    if (isMessagingStyle) {
                        val msgs =
                            notif?.extras?.getParcelableArray(
                                Notification.EXTRA_MESSAGES,
                                Parcelable::class.java,
                            )
                        if (msgs != null && msgs.isNotEmpty()) {
                            Notification.MessagingStyle.Message
                                .getMessagesFromBundleArray(msgs)
                                .maxByOrNull { it.timestamp }
                        } else null
                    } else null
                val latestMessageTime = lastMessage?.timestamp ?: 0L

                val refreshVisible = updateVisibleNotifications &&
                    _notificationEvents.value.any { it.sbn.key == sbn.key }
                if (isMessagingStyle && latestMessageTime > 0L) {
                    val previous = seenMessagingTimestamps.put(sbn.key, latestMessageTime)
                    if (previous != null && previous == latestMessageTime && !refreshVisible) return
                } else {
                    if (!seenNotificationKeys.add(sbn.key) && !refreshVisible) return
                }

                val icon =
                    try {
                        context.packageManager.getApplicationIcon(pkg)
                    } catch (_: Exception) {
                        null
                    }
                val appName =
                    try {
                        context.packageManager
                            .getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0))
                            .toString()
                    } catch (_: Exception) {
                        pkg
                    }

                val allNotifActions = sbn.notification?.actions ?: emptyArray()

                val actions =
                    allNotifActions
                        .filter { a -> a.remoteInputs.isNullOrEmpty() && a.actionIntent != null }
                        .take(2)
                        .mapNotNull { a ->
                            a.title?.let { CocoonEvent.NotificationAction(label = it, action = a) }
                        }

                val replyAction =
                    allNotifActions
                        .firstOrNull { a ->
                            !a.remoteInputs.isNullOrEmpty() && a.actionIntent != null
                        }
                        ?.let { a ->
                            val remoteInput = a.remoteInputs!!.first()
                            CocoonEvent.ReplyAction(
                                label = a.title ?: remoteInput.label ?: "Reply",
                                action = a,
                                remoteInput = remoteInput,
                            )
                        }

                var senderIcon: Drawable? = null
                var senderName: String? = null
                var latestMessageText: String? = null
                var isConversation = false
                var isGroupConversation = false
                var conversationTitle: String? = null
                if (
                    notif != null &&
                        isMessagingStyle &&
                        notif.extras != null
                ) {
                    isConversation = true
                    isGroupConversation = notif.extras.getBoolean(
                        Notification.EXTRA_IS_GROUP_CONVERSATION, false
                    )
                    conversationTitle = notif.extras.getCharSequence(
                        Notification.EXTRA_CONVERSATION_TITLE
                    )?.toString()?.takeIf { it.isNotEmpty() }
                    if (lastMessage != null) {
                        val sender = lastMessage.senderPerson
                        senderName = sender?.name?.toString()
                        latestMessageText = lastMessage.text?.toString()
                        senderIcon =
                            try {
                                sender?.icon?.loadDrawable(context)
                            } catch (_: Exception) {
                                null
                            }
                    }

                    if (senderIcon == null) {
                        senderIcon =
                            try {
                                notif.extras
                                    .getParcelable(
                                        Notification.EXTRA_CONVERSATION_ICON,
                                        Icon::class.java,
                                    )
                                    ?.loadDrawable(context)
                            } catch (_: Exception) {
                                null
                            }
                    }

                    if (senderIcon == null) {
                        senderIcon =
                            try {
                                notif.getLargeIcon()?.loadDrawable(context)
                            } catch (_: Exception) {
                                null
                            }
                    }
                }

                val notificationImage = extractNotificationImage(extras, sbn)

                val event =
                    CocoonEvent.Notification(
                        sbn = sbn,
                        title = title,
                        text = latestMessageText ?: text,
                        appIcon = icon,
                        appName = appName,
                        progress = if (hasProgress && !indeterminate) progressRaw else -1,
                        progressMax = progressMax.coerceAtLeast(1),
                        isProgressIndeterminate = indeterminate,
                        actions = actions,
                        replyAction = replyAction,
                        isConversation = isConversation,
                        isGroupConversation = isGroupConversation,
                        conversationTitle = conversationTitle,
                        senderIcon = senderIcon,
                        senderName = senderName,
                        groupKey = groupKey,
                        notificationImage = notificationImage,
                    )
                activeNotifications[sbn.key] = sbn
                onNotificationPosted?.invoke(event)
                notificationFlow.tryEmit(event)
            }
        }

    fun startListening() {
        if (listening) return
        listening = true
        if (!handlerAdded) {
            handlerAdded = true
            // A handler cannot be removed again; it ignores events while not listening.
            notificationListener.addNotificationHandler(notificationHandler)
        }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        activeNotifications.clear()
        seenNotificationKeys.clear()
        seenMessagingTimestamps.clear()
        timerJob?.cancel()
        timerJob = null
        _timerEvent.value = null
        _stopwatchEvent.value = null
        _alarmEvent.value = null
        _callEvents.value = emptyList()
        _notificationEvents.value = emptyList()
        _promotedOngoingEvents.value = emptyList()
        _sportsEvents.value = emptyList()
        _nowPlayingEvent.value = null
        _audioRecordingEvent.value = null
        recorderPackage = null
        recorderNotifKey = null
        pauseStartMs = 0L
        accumulatedPauseMs = 0L
    }

    fun clearAudioRecording() {
        _audioRecordingEvent.value = null
        recorderPackage = null
        recorderNotifKey = null
        pauseStartMs = 0L
        accumulatedPauseMs = 0L
    }

    fun dismissNotification(event: CocoonEvent.Notification) {
        _notificationEvents.value = _notificationEvents.value.filter { it.id != event.id }
    }

    fun coalesceNotification(event: CocoonEvent.Notification) {
        if (!isActiveNotification(event)) return
        val current = _notificationEvents.value.toMutableList()
        current.removeAll { it.id == event.id }
        current.add(0, event)
        _notificationEvents.value = current
    }

    fun isActiveNotification(event: CocoonEvent.Notification): Boolean =
        listening && activeNotifications[event.sbn.key] === event.sbn

    fun clearTimer() {
        _timerEvent.value = null
        timerOriginalDurationMs = 0L
    }

    fun clearStopwatch() {
        _stopwatchEvent.value = null
    }

    fun clearAlarm() {
        _alarmEvent.value = null
    }

    fun clearCall(key: String) {
        _callEvents.value = _callEvents.value.filter { it.sbn.key != key }
    }

    private fun handleTimer(
        sbn: StatusBarNotification,
        extras: Bundle,
        actionLabels: List<String> = emptyList(),
        actionIntents: List<String> = emptyList(),
    ) {
        val label = extras.getString("android.title") ?: context.getString(R.string.cocoon_timer)
        val icon =
            try {
                context.packageManager.getApplicationIcon(sbn.packageName)
            } catch (_: Exception) {
                null
            }

        val hasPauseIntent = actionIntents.any { it == DeskClockActions.PAUSE_TIMER }
        val hasStartIntent = actionIntents.any { it == DeskClockActions.START_TIMER }
        val isPaused = when {
            hasStartIntent -> true
            hasPauseIntent -> false
            else -> {
                val hasPauseLabel = actionLabels.any { it.contains("pause") }
                val hasResumeLabel = actionLabels.any {
                    it.contains("resume") || it.contains("play") ||
                        (it.contains("start") && !it.contains("stop"))
                }
                hasResumeLabel && !hasPauseLabel
            }
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val chronoBase = extractChronometerBase(sbn)
        val previous = _timerEvent.value.takeIf { timerNotificationKey == sbn.key }
        val givenEnd = chronoBase.takeIf { it > 0L }
            ?: sbn.notification.`when`.takeIf { it > nowWall }?.let { nowElapsed + it - nowWall }
        // Some clocks only write the time left, "14:39", and post again as it counts down.
        val textLeft = if (givenEnd == null) parseClockTextMs(extras) else null
        val endElapsed = givenEnd
            ?: textLeft?.let { nowElapsed + it }
            ?: previous?.endElapsedRealtimeMs
        val remaining = textLeft
            ?: if (isPaused && previous?.isPaused == true) previous.remainingMs
            else endElapsed?.let { (it - nowElapsed).coerceAtLeast(0L) }
        val endTimeMs = endElapsed?.let { nowWall + it - nowElapsed } ?: 0L

        val actions = extractNotificationActions(sbn)
        val isNewTimer = timerNotificationKey != sbn.key
        if (isNewTimer && endTimeMs > 0L) {
            timerOriginalDurationMs = (endTimeMs - System.currentTimeMillis()).coerceAtLeast(1000L)
        }
        val event =
            CocoonEvent.Timer(
                owner = CocoonEventOwner(sbn),
                label = label,
                endTimeMs = endTimeMs,
                endElapsedRealtimeMs = endElapsed,
                remainingMs = remaining,
                originalDurationMs = timerOriginalDurationMs,
                appIcon = icon,
                isPaused = isPaused,
                actions = actions,
            )
        timerNotificationKey = sbn.key
        _timerEvent.value = event
        onTimerEvent?.invoke(event)

        timerJob?.cancel()
        if (endTimeMs > 0L && !isPaused) {
            val remainingMs = endTimeMs - System.currentTimeMillis()
            timerJob =
                applicationScope.launch {
                    delay((remainingMs + 3_000L).coerceAtLeast(3_000L))
                    _timerEvent.value = null
                }
        }
    }

    private fun handleStopwatch(
        sbn: StatusBarNotification,
        extras: Bundle,
        actionLabels: List<String> = emptyList(),
        actionIntents: List<String> = emptyList(),
    ) {
        val label = extras.getString("android.title") ?: ""
        val icon =
            try {
                context.packageManager.getApplicationIcon(sbn.packageName)
            } catch (_: Exception) {
                null
            }

        val hasPauseIntent = actionIntents.any { it == DeskClockActions.PAUSE_STOPWATCH }
        val hasStartIntent = actionIntents.any { it == DeskClockActions.START_STOPWATCH }
        val hasLapIntent = actionIntents.any { it == DeskClockActions.LAP_STOPWATCH }
        val isRunning = when {
            hasPauseIntent || hasLapIntent -> true
            hasStartIntent -> false
            else -> actionLabels.any { it.contains("pause") || it.contains("lap") }
        }

        var startTimeMs = System.currentTimeMillis()
        val chronoBase = extractChronometerBase(sbn)
        if (chronoBase > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - chronoBase
            if (elapsed > 0L) startTimeMs = System.currentTimeMillis() - elapsed
        }

        val actions = extractNotificationActions(sbn)
        val event =
            CocoonEvent.Stopwatch(
                owner = CocoonEventOwner(sbn),
                label = label,
                startTimeMs = startTimeMs,
                isRunning = isRunning,
                appIcon = icon,
                actions = actions,
            )
        stopwatchNotificationKey = sbn.key
        _stopwatchEvent.value = event
    }

    private fun extractChronometerBase(sbn: StatusBarNotification): Long {
        val notification = sbn.notification
        val packageContext = runCatching {
            context.createPackageContext(sbn.packageName, Context.CONTEXT_RESTRICTED)
        }.getOrDefault(context)
        sequenceOf(notification.bigContentView, notification.contentView, notification.headsUpContentView)
            .filterNotNull().forEach { remoteViews ->
                val base = runCatching {
                    findChronometer(remoteViews.apply(packageContext, FrameLayout(packageContext)))?.base
                }.getOrNull()
                if (base != null) return base
            }
        if (notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && notification.`when` > 0L) {
            return SystemClock.elapsedRealtime() + notification.`when` - System.currentTimeMillis()
        }
        return 0L
    }

    private fun findChronometer(view: View): Chronometer? {
        if (view is Chronometer) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findChronometer(view.getChildAt(i))?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun extractNotificationActions(
        sbn: StatusBarNotification
    ): List<CocoonEvent.NotificationAction> {
        return sbn.notification
            ?.actions
            ?.filter { a -> a.remoteInputs.isNullOrEmpty() && a.actionIntent != null }
            ?.take(3)
            ?.mapNotNull { a ->
                a.title?.let { CocoonEvent.NotificationAction(label = it, action = a) }
            } ?: emptyList()
    }

    private fun handleAlarm(sbn: StatusBarNotification, extras: Bundle) {
        val label = extras.getString("android.title") ?: context.getString(R.string.cocoon_alarm)
        val isRinging = sbn.notification.category == Notification.CATEGORY_ALARM
        val icon =
            try {
                context.packageManager.getApplicationIcon(sbn.packageName)
            } catch (_: Exception) {
                null
            }
        val event =
            CocoonEvent.Alarm(
                owner = CocoonEventOwner(sbn),
                label = label,
                triggerTimeMs = sbn.notification.`when`,
                isRinging = isRinging,
                appIcon = icon,
            )
        _alarmEvent.value = event
        onAlarmEvent?.invoke(event)
    }

    private fun resolveAppName(packageName: String): String =
        try {
            val ai = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            ""
        }

    private fun handleCallNotification(
        sbn: StatusBarNotification,
        extras: Bundle,
        callInfo: CallNotificationInfo,
    ) {
        val person = extras.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val callerName =
            if (callInfo.isLegacyTelegram) text?.takeIf { it.isNotBlank() } ?: title
            else title ?: person?.name?.toString()
        val number = if (callInfo.isLegacyTelegram) null else text
        val callerPhoto =
            try {
                sbn.notification?.getLargeIcon()?.loadDrawable(context)
                    ?: person?.icon?.loadDrawable(context)
            } catch (_: Exception) {
                null
            }

        val allActions = sbn.notification?.actions ?: emptyArray()
        val actions =
            allActions
                .filter { a -> a.remoteInputs.isNullOrEmpty() && a.actionIntent != null }
                .take(3)
                .mapNotNull { a ->
                    a.title?.let { CocoonEvent.NotificationAction(label = it, action = a) }
                }

        val callType = if (callInfo.isIncoming) "Phone:incoming" else "Phone:active"

        val icon =
            try {
                context.packageManager.getApplicationIcon(sbn.packageName)
            } catch (_: Exception) {
                null
            }

        val callWhen = sbn.notification?.`when` ?: 0L
        val previousCall = _callEvents.value.firstOrNull { it.sbn.key == sbn.key }
        val callStart = when {
            callType == "Phone:incoming" -> 0L
            callWhen > 0L && extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) -> callWhen
            previousCall?.callType == callType -> previousCall.callStartTimeMs
            else -> 0L
        }

        val event =
            CocoonEvent.Call(
                sbn = sbn,
                callerName = callerName,
                number = number,
                appIcon = icon,
                callerPhoto = callerPhoto,
                callType = callType,
                callStartTimeMs = callStart,
                actions = actions,
                createdAt = previousCall?.takeIf { it.callType == callType }?.createdAt
                    ?: System.currentTimeMillis(),
            )

        val current = _callEvents.value.toMutableList()
        current.removeAll { it.sbn.key == sbn.key }
        current.add(0, event)
        _callEvents.value = current
    }

    private fun actionIconResName(action: Notification.Action, pkg: String): String? {
        val icon = action.getIcon() ?: return null
        val resId = try { icon.resId } catch (_: Exception) { 0 }
        if (resId == 0) return null
        return try {
            context.packageManager.getResourcesForApplication(pkg).getResourceEntryName(resId)
        } catch (_: Exception) {
            null
        }
    }

    private fun actionIntentString(action: Notification.Action): String? {
        val pi = action.actionIntent ?: return null
        return try {
            pi.intent?.action
        } catch (_: Exception) {
            null
        }
    }

    private fun parseClockTextMs(extras: Bundle): Long? {
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return null
        val match = Regex("""(\d+):(\d+)(?::(\d+))?""").find(text) ?: return null
        val a = match.groupValues[1].toLongOrNull() ?: return null
        val b = match.groupValues[2].toLongOrNull() ?: return null
        val c = match.groupValues[3].toLongOrNull()
        val secs = if (c != null) a * 3600 + b * 60 + c else a * 60 + b
        return secs * 1000L
    }

    private enum class MaterialIconSet(val patterns: List<String>) {
        Play(listOf("play_arrow", "media_play", "play_circle", "play")),
        Pause(listOf("pause_circle", "media_pause", "pause")),
        Stop(listOf("stop_circle", "media_stop", "stop")),
    }

    private object DeskClockActions {
        private const val PREFIX = "com.android.deskclock.action."
        const val START_TIMER = PREFIX + "START_TIMER"
        const val PAUSE_TIMER = PREFIX + "PAUSE_TIMER"
        const val RESET_TIMER = PREFIX + "RESET_TIMER"
        const val ADD_MINUTE_TIMER = PREFIX + "ADD_MINUTE_TIMER"
        const val SHOW_TIMER = PREFIX + "SHOW_TIMER"
        const val START_STOPWATCH = PREFIX + "START_STOPWATCH"
        const val PAUSE_STOPWATCH = PREFIX + "PAUSE_STOPWATCH"
        const val RESET_STOPWATCH = PREFIX + "RESET_STOPWATCH"
        const val LAP_STOPWATCH = PREFIX + "LAP_STOPWATCH"
        const val SHOW_STOPWATCH = PREFIX + "SHOW_STOPWATCH"
        const val ALARM_SNOOZE = "com.android.deskclock.ALARM_SNOOZE"
        const val ALARM_DISMISS = "com.android.deskclock.ALARM_DISMISS"
    }

    private fun String.matchesMaterial(set: MaterialIconSet): Boolean =
        set.patterns.any { this.contains(it) }

    private fun isPromotable(sbn: StatusBarNotification, extras: Bundle): Boolean {
        val notification = sbn.notification ?: return false

        if (notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0) return true

        return notification.hasPromotableCharacteristics()
    }

    private fun handlePromotedOngoing(sbn: StatusBarNotification, extras: Bundle, pkg: String) {
        val shortCritical =
            try {
                sbn.notification?.shortCriticalText?.toString()
                    ?: extras.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
            } catch (_: Exception) {
                extras.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
            }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val appName = resolveAppName(pkg)
        val icon = loadNotificationIcon(sbn, pkg)

        val actions = extractNotificationActions(sbn)

        val progressRaw = extras.getInt("android.progress", -1)
        val progressMax = extras.getInt("android.progressMax", 0)
        val indeterminate = extras.getBoolean("android.progressIndeterminate", false)
        val progress =
            if (progressRaw >= 0 && progressMax > 0)
                (progressRaw.toFloat() / progressMax.toFloat()).coerceIn(0f, 1f)
            else -1f

        val event =
            CocoonEvent.PromotedOngoing(
                shortText = shortCritical,
                title = title,
                text = text,
                appName = appName,
                appIcon = icon,
                sbn = sbn,
                actions = actions,
                progress = progress,
                isIndeterminate = indeterminate,
            )

        val current = _promotedOngoingEvents.value.toMutableList()
        current.removeAll { it.sbn.key == sbn.key }
        current.add(0, event)
        _promotedOngoingEvents.value = current
    }

    fun clearPromotedOngoing(key: String) {
        _promotedOngoingEvents.value = _promotedOngoingEvents.value.filter { it.sbn.key != key }
    }

    fun clearSportsEvent(key: String) {
        _sportsEvents.value = _sportsEvents.value.filter { it.key != key }
    }

    fun clearNowPlaying() {
        _nowPlayingEvent.value = null
    }

    private fun handleNowPlaying(sbn: StatusBarNotification, extras: Bundle) {
        val title = extras.getCharSequence("android.title")?.toString() ?: return
        val byMatch = Regex("""(.+?)\s+by\s+(.+)""", RegexOption.IGNORE_CASE).find(title)
        val dashParts = if (byMatch == null) title.split(" - ", " – ", limit = 2) else null
        val songTitle: String
        val artist: String
        when {
            byMatch != null -> {
                songTitle = byMatch.groupValues[1].trim()
                artist = byMatch.groupValues[2].trim()
            }
            dashParts != null && dashParts.size == 2 -> {
                songTitle = dashParts[0].trim()
                artist = dashParts[1].trim()
            }
            else -> {
                songTitle = title
                artist = ""
            }
        }

        val allActions = sbn.notification?.actions ?: emptyArray()
        val notifActions = allActions.mapNotNull { a ->
            a.title?.let { CocoonEvent.NotificationAction(label = it, action = a) }
        }
        val appIcon = loadNotificationIcon(sbn, sbn.packageName)

        _nowPlayingEvent.value = CocoonEvent.NowPlaying(
            songTitle = songTitle,
            artist = artist,
            key = sbn.key,
            sbn = sbn,
            appIcon = appIcon,
            actions = notifActions,
        )
    }

    private fun handleSportsScore(
        sbn: StatusBarNotification,
        extras: Bundle,
        forceCapture: Boolean = false,
    ): Boolean {
        val title = extras.getCharSequence("android.title")?.toString() ?: return false
        val text = extras.getCharSequence("android.text")?.toString() ?: ""

        val allFields = listOf(title.trim(), text.trim())
        val scoreMatch = allFields.firstNotNullOfOrNull { SCORE_PATTERN.find(it) }

        var team1Name: String
        var team2Name: String
        var score1 = ""
        var score2 = ""

        if (scoreMatch != null) {
            team1Name = scoreMatch.groupValues[1].trim()
            score1 = scoreMatch.groupValues[2]
            score2 = scoreMatch.groupValues[3]
            team2Name = scoreMatch.groupValues[4].trim()
                .replace(Regex("""\s*[·•|].*"""), "")
        } else {
            val combined = "$title $text"
            val vsMatch = VS_PATTERN.find(combined)
            if (vsMatch != null) {
                team1Name = vsMatch.groupValues[1].trim()
                    .replace(Regex("""^.*[·•|]\s*"""), "")
                team2Name = vsMatch.groupValues[2].trim()
                    .replace(Regex("""\s*[·•|].*$"""), "")
            } else if (forceCapture) {
                val parts = text.split("·", "•", "|", " - ", " – ")
                    .map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size >= 2) {
                    team1Name = parts[0]
                    team2Name = parts[1]
                } else {
                    team1Name = text.ifEmpty { title }
                    team2Name = ""
                }
            } else {
                return false
            }
        }

        val isOngoing = sbn.isOngoing
        val status = when {
            score1.isNotEmpty() && !isOngoing -> CocoonEvent.GameStatus.FINAL
            score1.isNotEmpty() && isOngoing -> CocoonEvent.GameStatus.LIVE
            isOngoing -> CocoonEvent.GameStatus.PRE_GAME
            else -> CocoonEvent.GameStatus.FINAL
        }

        var statusDetail = ""
        if (score1.isNotEmpty()) {
            val shortCritical = try {
                sbn.notification?.shortCriticalText?.toString()
                    ?: extras.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
            } catch (_: Exception) {
                extras.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
            }
            statusDetail = shortCritical
                .replace(score1, "").replace(score2, "")
                .replace("-", "").replace("–", "").replace(":", "")
                .trim()
        }

        val allText = "$title · $text"
        val league = allText.split("·", "•", "|")
            .map { it.trim() }
            .firstOrNull { part ->
                part.length in 2..30 &&
                    !part.any { it.isDigit() } &&
                    part != team1Name && part != team2Name
            } ?: ""

        val commentary = extras.getCharSequence("android.bigText")?.toString()
            ?: extras.getString("android.subText") ?: ""

        val appIcon = loadNotificationIcon(sbn, sbn.packageName)

        val event = CocoonEvent.Sports(
            team1Name = team1Name,
            team2Name = team2Name,
            score1 = score1,
            score2 = score2,
            status = status,
            statusDetail = statusDetail,
            league = league,
            commentary = commentary,
            key = sbn.key,
            sbn = sbn,
            appIcon = appIcon,
        )

        val current = _sportsEvents.value.toMutableList()
        current.removeAll { it.key == sbn.key }
        current.add(0, event)
        _sportsEvents.value = current
        return true
    }

    private fun extractNotificationImage(extras: Bundle, sbn: StatusBarNotification): Drawable? {
        try {
            extras.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java)
                ?.loadDrawable(context)?.let { return it }
        } catch (_: Exception) {}

        try {
            extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
                ?.let { return BitmapDrawable(context.resources, it) }
        } catch (_: Exception) {}

        return null
    }

    private fun loadNotificationIcon(sbn: StatusBarNotification, pkg: String): Drawable? {
        return try {
            sbn.notification?.smallIcon?.loadDrawable(context)
        } catch (_: Exception) {
            null
        }
            ?: try {
                context.packageManager.getApplicationIcon(pkg)
            } catch (_: Exception) {
                null
            }
    }
}
