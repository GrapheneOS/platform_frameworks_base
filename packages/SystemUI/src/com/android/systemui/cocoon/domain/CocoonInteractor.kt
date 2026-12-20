package com.android.systemui.cocoon.domain

import com.android.systemui.classifier.domain.interactor.FalsingInteractor
import com.android.systemui.classifier.FalsingClassifier
import android.util.Log
import android.app.PendingIntent
import com.android.systemui.cocoon.CocoonLockscreenState
import android.app.Notification
import android.media.AudioManager
import android.net.Uri
import com.android.systemui.cocoon.data.CocoonEventRepository
import com.android.systemui.cocoon.events.data.ForegroundApp
import com.android.systemui.cocoon.events.data.observeForegroundApp
import com.android.systemui.cocoon.events.model.CocoonEvent
import com.android.systemui.cocoon.events.model.CocoonEventOwner
import com.android.systemui.cocoon.model.CocoonState
import com.android.systemui.cocoon.model.CocoonUiState
import com.android.systemui.cocoon.events.model.RecordingState
import com.android.systemui.cocoon.shared.CocoonActions
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.shade.data.repository.ShadeRepository
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.KeyguardIndicationController
import com.android.systemui.statusbar.NotificationLockscreenUserManager
import com.android.systemui.statusbar.StatusBarState
import com.android.systemui.statusbar.notification.collection.notifcollection.CommonNotifCollection
import com.android.systemui.statusbar.notification.collection.notifcollection.NotifCollectionListener
import com.android.systemui.statusbar.notification.interruption.KeyguardNotificationVisibilityProvider
import com.android.systemui.statusbar.policy.KeyguardStateController
import com.android.systemui.statusbar.policy.ZenModeController
import com.android.systemui.util.settings.GlobalSettings
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@SysUISingleton
class CocoonInteractor
@Inject
constructor(
    @Application private val applicationScope: CoroutineScope,
    private val repository: CocoonEventRepository,
    val settings: CocoonSettings,
    private val statusBarStateController: StatusBarStateController,
    private val keyguardStateController: KeyguardStateController,
    val sliderHapticsViewModelFactory: SliderHapticsViewModel.Factory,
    private val activityStarter: ActivityStarter,
    private val indicationController: KeyguardIndicationController,
    private val shadeInteractor: ShadeInteractor,
    private val shadeRepository: ShadeRepository,
    private val zenModeController: ZenModeController,
    private val globalSettings: GlobalSettings,
    private val audioManager: AudioManager,
    private val lockscreenUserManager: NotificationLockscreenUserManager,
    private val notifCollection: CommonNotifCollection,
    private val keyguardNotificationVisibilityProvider: KeyguardNotificationVisibilityProvider,
    private val security: CocoonSecurity,
    private val lockscreenState: CocoonLockscreenState,
    private val falsingInteractor: FalsingInteractor,
) : CocoonActions {
    private val _uiState = MutableStateFlow(CocoonUiState())
    val uiState: StateFlow<CocoonUiState> = _uiState.asStateFlow()
    private val _keyguardArrivals = MutableSharedFlow<Set<String>>(extraBufferCapacity = 8)
    val keyguardArrivals: SharedFlow<Set<String>> = _keyguardArrivals.asSharedFlow()
    private var eventsBuiltForKeyguard = false
    override val chargerReadings = repository.system.chargerReadings

    private val _lockscreenPrivacyTick = MutableStateFlow(0)
    private val foregroundApp = MutableStateFlow<ForegroundApp?>(null)

    private fun CocoonEvent.isOwnedBy(app: ForegroundApp?): Boolean =
        app != null && owner?.matches(app.packageName, app.userId) == true

    private fun CocoonEvent.staysVisibleInOwnerApp(): Boolean =
        when (this) {
            is CocoonEvent.Call -> callType == "Phone:incoming"
            is CocoonEvent.Alarm -> isRinging
            is CocoonEvent.Notification -> isActiveCall()
            else -> false
        }

    private val autoDismissJobs = ConcurrentHashMap<String, Job>()
    @Volatile private var notifAlertJob: Job? = null

    private val dismissedEventIds = MutableStateFlow<Set<String>>(emptySet())
    private val _closeTargetOwners = MutableStateFlow<Map<CocoonEventOwner, Boolean>>(emptyMap())
    internal val closeTargetOwners = _closeTargetOwners.asStateFlow()

    override var onFocusableRequested: ((Boolean) -> Unit)? = null

    var onCollapseRequested: (() -> Unit)? = null

    private var isInitialized = false

    @Volatile private var panelBlocking = false
    private val _isPanelExpanded = MutableStateFlow(false)
    
    val isPanelExpanded: StateFlow<Boolean> = _isPanelExpanded.asStateFlow()
    
    val qsExpansion: StateFlow<Float> = shadeRepository.qsExpansion
    
    val legacyShadeExpansion: StateFlow<Float> = shadeRepository.legacyShadeExpansion
    val isShadeInteracting = shadeInteractor.isUserInteracting
    private val _isOnKeyguard = MutableStateFlow(false)
    val isOnKeyguard: StateFlow<Boolean> = _isOnKeyguard.asStateFlow()
    private val _isKeyguardFadingAway = MutableStateFlow(false)
    val isKeyguardFadingAway: StateFlow<Boolean> = _isKeyguardFadingAway.asStateFlow()
    private val _isBouncerShowing = MutableStateFlow(false)
    val isBouncerShowing: StateFlow<Boolean> = _isBouncerShowing.asStateFlow()
    private val _isDozing = MutableStateFlow(statusBarStateController.isDozing)
    val isDozing: StateFlow<Boolean> = _isDozing.asStateFlow()
    private val _dozeAmount = MutableStateFlow(0f)
    
    val dozeAmount: StateFlow<Float> = _dozeAmount.asStateFlow()
    private val _isDreaming = MutableStateFlow(statusBarStateController.isDreaming)
    val isDreaming: StateFlow<Boolean> = _isDreaming.asStateFlow()

    private val statusBlocking: Boolean
        get() = _isDozing.value || _isDreaming.value

    companion object {
        private const val TAG = "CocoonInteractor"
        private const val NOTIF_ALERT_DURATION_MS = 4500L

        private fun CocoonEvent.Notification.isActiveCall(): Boolean {
            val extras = sbn.notification?.extras ?: return false
            return extras.containsKey(Notification.EXTRA_ANSWER_INTENT) ||
                extras.containsKey(Notification.EXTRA_DECLINE_INTENT) ||
                extras.containsKey(Notification.EXTRA_HANG_UP_INTENT)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun init() {
        if (isInitialized) return
        isInitialized = true

        settings.init()
        // What may be shown depends on the options, so they are applied again when one changes.
        applicationScope.launch {
            lockscreenState.options.collect { _lockscreenPrivacyTick.update { it + 1 } }
        }

        applicationScope.launch {
            settings.isEnabled.flatMapLatest { enabled ->
                if (enabled) observeForegroundApp().onStart { emit(null) } else flowOf(null)
            }.collect { app ->
                foregroundApp.value = app
                val alert = _uiState.value.notificationAlert
                if (alert != null && !alert.staysVisibleInOwnerApp() && alert.isOwnedBy(app)) {
                    dismissNotificationAlert()
                }
            }
        }

        repository.system.onChargingStarted = { scheduleAutoDismiss(it) }
        repository.system.onRingerChanged = { scheduleAutoDismiss(it) }
        repository.system.onClipboardCopied = { scheduleAutoDismiss(it) }

        repository.notification.activeMediaPackageProvider = { repository.media.activeMediaPackage }
        repository.notification.onNotificationPosted = repository.notification::coalesceNotification
        repository.notification.onNotificationRemoved = { key ->
            if (_uiState.value.notificationAlert?.sbn?.key == key) dismissNotificationAlert()
        }
        repository.notification.onAlarmEvent = {
            scheduleAutoDismiss(it, if (it.isRinging) 30_000L else 5_000L)
        }

        repository.media.onMediaSessionLost = { repository.media.clear() }

        repository.biometric.onBiometricUnlock = { scheduleAutoDismiss(it) }

        applicationScope.launch {
            repository.notification.audioRecordingEvent.collect { event ->
                if (event?.state == RecordingState.SAVED) {
                    scheduleAutoDismiss(event, 5_000L)
                }
            }
        }

        applicationScope.launch {
            repository.notification.notificationFlow.collect { notification ->
                if (!repository.notification.isActiveNotification(notification)) return@collect
                showNotificationAlert(notification)
            }
        }

        applicationScope.launch {
            combine(
                _uiState.map { state ->
                    state.shouldShow &&
                        state.events.any { it is CocoonEvent.Media && it.isPlaying && it.duration > 0L }
                },
                _isPanelExpanded,
                qsExpansion.map { it > 0f },
            ) { mediaActive, panelExpanded, qsOpen ->
                mediaActive && !panelExpanded && !qsOpen
            }.distinctUntilChanged().collect { needsPolling ->
                if (needsPolling) repository.media.startProgressPolling()
                else repository.media.stopProgressPolling()
            }
        }

        _isOnKeyguard.value = statusBarStateController.state == StatusBarState.KEYGUARD
        _isKeyguardFadingAway.value = keyguardStateController.isKeyguardFadingAway
        _isBouncerShowing.value = keyguardStateController.isPrimaryBouncerShowing

        keyguardStateController.addCallback(
            object : KeyguardStateController.Callback {
                override fun onKeyguardFadingAwayChanged() {
                    _isKeyguardFadingAway.value = keyguardStateController.isKeyguardFadingAway
                }

                override fun onPrimaryBouncerShowingChanged() {
                    _isBouncerShowing.value = keyguardStateController.isPrimaryBouncerShowing
                }

                override fun onUnlockedChanged() {
                    _lockscreenPrivacyTick.update { it + 1 }
                }
            }
        )

        lockscreenUserManager.addNotificationStateChangedListener {
            _lockscreenPrivacyTick.update { it + 1 }
        }

        keyguardNotificationVisibilityProvider.addOnStateChangedListener {
            _lockscreenPrivacyTick.update { it + 1 }
        }

        notifCollection.addCollectionListener(
            object : NotifCollectionListener {
                override fun onRankingApplied() {
                    if (_isOnKeyguard.value) {
                        _lockscreenPrivacyTick.update { it + 1 }
                    }
                }
            }
        )

        statusBarStateController.addCallback(
            object : StatusBarStateController.StateListener {
                override fun onExpandedChanged(isExpanded: Boolean) {
                    onPanelExpandedChanged(isExpanded)
                }

                override fun onStateChanged(newState: Int) {
                    _isOnKeyguard.value = newState == StatusBarState.KEYGUARD
                    if (newState != StatusBarState.SHADE) dismissNotificationAlert()
                    updateChipVisibility()
                }

                override fun onDozingChanged(dozing: Boolean) {
                    _isDozing.value = dozing
                    updateChipVisibility()
                }

                override fun onDozeAmountChanged(linear: Float, eased: Float) {
                    _dozeAmount.value = linear
                }

                override fun onDreamingChanged(dreaming: Boolean) {
                    _isDreaming.value = dreaming
                    updateChipVisibility()
                }
            }
        )

        indicationController.addIndicationListener { type, text ->
            val indicationType = mapIndicationType(type) ?: return@addIndicationListener
            if (indicationType == CocoonEvent.KeyguardIndication.IndicationType.BIOMETRIC &&
                !settings.isKeyguardBiometricUnlockEventsActive()) {
                return@addIndicationListener
            }
            if (text != null && text.isNotEmpty()) {
                val event = CocoonEvent.KeyguardIndication(
                    text = text.toString(),
                    indicationType = indicationType,
                )
                repository.updateIndicationEvent(event)
                scheduleAutoDismiss(event)
            } else {
                repository.clearIndicationEvent(indicationType)
            }
        }

        applicationScope.launch {
            combine(
                settings.isEnabled,
                settings.isKeyguardEnabled,
                settings.isKeyguardMusicPillEnabled,
                settings.disabledEventTypes,
                settings.keyguardDisabledEventTypes,
            ) { enabled, keyguardEnabled, pillEnabled, _, _ ->
                Triple(enabled, keyguardEnabled, pillEnabled)
            }.collect { (enabled, keyguardEnabled, pillEnabled) ->
                if (!settings.isNotificationEventsActive()) dismissNotificationAlert()
                if (enabled || keyguardEnabled || pillEnabled) repository.startListening()
                else {
                    repository.stopListening()
                    autoDismissJobs.values.forEach { it.cancel() }
                    autoDismissJobs.clear()
                    dismissedEventIds.value = emptySet()
                    repository.clearAllIndicationEvents()
                    eventsBuiltForKeyguard = false
                    _uiState.value = CocoonUiState()
                }
            }
        }

        applicationScope.launch {
            settings.isHeadsUpEnabled.collect { enabled ->
                if (!enabled) dismissNotificationAlert()
            }
        }

        applicationScope.launch {
            combine(
                repository.events,
                combine(settings.disabledEventTypes, settings.keyguardDisabledEventTypes) { a, b ->
                    a to b
                },
                combine(settings.isEnabled, settings.isKeyguardEnabled) { enabled, kgEnabled ->
                    enabled to kgEnabled
                },
                combine(settings.isKeyguardMusicPillEnabled, _lockscreenPrivacyTick) { pill, tick ->
                    pill to tick
                },
                combine(_isOnKeyguard, foregroundApp, dismissedEventIds) { kg, app, dismissed ->
                    Triple(kg, app, dismissed)
                },
            ) { raw, _, (enabled, kgEnabled), (pillEnabled, _), (kg, app, dismissed) ->
                if (dismissed.isNotEmpty()) {
                    val liveIds = raw.mapTo(HashSet()) { it.id }
                    dismissedEventIds.update { ids -> ids.intersect(liveIds) }
                }
                val enabledEvents = raw.filter { event ->
                    event.id !in dismissed &&
                        (if (kg && event is CocoonEvent.Media) pillEnabled
                        else (if (kg) kgEnabled else enabled) && settings.isEventEnabled(event, kg))
                }
                Triple(enabledEvents, kg, app)
            }.collect { (rawEvents, onKeyguard, app) ->
                _closeTargetOwners.value =
                    if (onKeyguard) emptyMap()
                    else buildMap {
                        for (event in rawEvents) {
                            val owner = event.owner ?: continue
                            if (event !is CocoonEvent.Notification && !event.staysVisibleInOwnerApp()) {
                                putIfAbsent(owner, event.supportsCircularChip())
                            }
                        }
                    }
                val events = rawEvents.mapNotNull { e ->
                    if (!onKeyguard && e is CocoonEvent.Notification) return@mapNotNull null
                    if (!onKeyguard && !e.staysVisibleInOwnerApp() && e.isOwnedBy(app)) {
                        return@mapNotNull null
                    }
                    if (onKeyguard && e is CocoonEvent.Charging) return@mapNotNull null
                    if (onKeyguard && e is CocoonEvent.AppSwitch) return@mapNotNull null
                    if (!onKeyguard && e is CocoonEvent.KeyguardIndication) return@mapNotNull null
                    if (onKeyguard) security.filter(e) else e
                }

                val current = _uiState.value

                val hasNewEvents = events.any { e -> current.events.none { it.id == e.id } }
                if (hasNewEvents && onKeyguard && eventsBuiltForKeyguard) {
                    val currentIds = current.events.mapTo(HashSet()) { it.id }
                    val arrivals = events.mapNotNullTo(HashSet()) { e ->
                        e.id.takeIf {
                            it !in currentIds &&
                                (e !is CocoonEvent.KeyguardIndication ||
                                    e.behavior.autoDismissMs != null)
                        }
                    }
                    if (arrivals.isNotEmpty()) _keyguardArrivals.tryEmit(arrivals)
                }
                eventsBuiltForKeyguard = onKeyguard

                val userInitiatedRefresh =
                    events.any { e ->
                        e is CocoonEvent.Torch &&
                            current.events.firstOrNull { it.id == e.id }?.let { it != e } == true
                    }

                val hasSignificantChange =
                    !hasNewEvents &&
                        events.any { e ->
                            val old =
                                current.events.firstOrNull { it.id == e.id } ?: return@any false
                            when {
                                e is CocoonEvent.Media && old is CocoonEvent.Media ->
                                    e.track != old.track || e.artist != old.artist
                                e is CocoonEvent.Notification && old is CocoonEvent.Notification ->
                                    e.title != old.title || e.text != old.text ||
                                        e.senderName != old.senderName
                                else -> false
                            }
                        }

                val newState =
                    when {
                        events.isEmpty() -> CocoonState.HIDDEN
                        panelBlocking || statusBlocking -> CocoonState.HIDDEN
                        else -> CocoonState.CHIP
                    }

                val prevPinnedId =
                    current.events.getOrNull(current.pinnedEventIndex)?.id

                val pinnedIndex =
                    when {
                        hasNewEvents -> {
                            val currentIds = current.events.map { it.id }.toSet()
                            events.indexOfFirst { it.id !in currentIds }.coerceAtLeast(0)
                        }
                        hasSignificantChange -> {
                            val idx =
                                events.indexOfFirst { e ->
                                    val old =
                                        current.events.firstOrNull { it.id == e.id }
                                            ?: return@indexOfFirst false
                                    when {
                                        e is CocoonEvent.Media && old is CocoonEvent.Media ->
                                            e.track != old.track || e.artist != old.artist
                                        e is CocoonEvent.Notification && old is CocoonEvent.Notification ->
                                            e.title != old.title || e.text != old.text ||
                                                e.senderName != old.senderName
                                        else -> false
                                    }
                                }
                            if (idx >= 0) idx
                            else resolveByIdOrFallback(prevPinnedId, events, current)
                        }
                        userInitiatedRefresh -> 0
                        else -> resolveByIdOrFallback(prevPinnedId, events, current)
                    }
                val shouldReset = hasNewEvents || userInitiatedRefresh || hasSignificantChange

                _uiState.value =
                    CocoonUiState(
                        events = events,
                        islandState = newState,
                        pinnedEventIndex = pinnedIndex,
                        manuallyHidden = if (shouldReset) false else current.manuallyHidden,
                        forceVisible = false,
                        notificationAlert = current.notificationAlert,
                    )
            }
        }
    }

    fun cycleNext() {
        val current = _uiState.value
        if (current.events.size <= 1) return
        val next = (current.pinnedEventIndex + 1) % current.events.size
        _uiState.value = current.copy(pinnedEventIndex = next)
    }

    fun cyclePrev() {
        val current = _uiState.value
        if (current.events.size <= 1) return
        val prev = (current.pinnedEventIndex - 1 + current.events.size) % current.events.size
        _uiState.value = current.copy(pinnedEventIndex = prev)
    }

    fun pinEventAt(index: Int) {
        val current = _uiState.value
        if (index < 0 || index >= current.events.size) return
        _uiState.value = current.copy(pinnedEventIndex = index)
    }

    override fun dismissEvent(event: CocoonEvent) {
        autoDismissJobs[event.id]?.cancel()
        autoDismissJobs.remove(event.id)
        if (event.behavior.suppressOnDismiss) {
            dismissedEventIds.update { it + event.id }
        }

        val current = _uiState.value
        val updatedEvents = current.events.filter { it.id != event.id }
        val newIndex =
            current.pinnedEventIndex.coerceAtMost((updatedEvents.size - 1).coerceAtLeast(0))

        _uiState.value =
            current.copy(
                events = updatedEvents,
                pinnedEventIndex = newIndex,
                islandState =
                    if (updatedEvents.isEmpty()) CocoonState.HIDDEN else current.islandState,
            )

        when (event) {
            is CocoonEvent.AudioRecording -> repository.notification.clearAudioRecording()
            is CocoonEvent.Sports -> {
                repository.smartspace.clearSportsEvent(event.key)
                repository.notification.clearSportsEvent(event.key)
            }
            is CocoonEvent.NowPlaying -> {}
            is CocoonEvent.PromotedOngoing ->
                repository.notification.clearPromotedOngoing(event.sbn.key)
            is CocoonEvent.Media -> repository.media.clear()
            is CocoonEvent.Bluetooth -> repository.connectivity.clearBluetooth()
            is CocoonEvent.Hotspot -> repository.connectivity.clearHotspot()
            is CocoonEvent.Charging -> repository.system.clearCharging()
            is CocoonEvent.Alarm -> repository.notification.clearAlarm()
            is CocoonEvent.Call -> repository.notification.clearCall(event.sbn.key)
            is CocoonEvent.Timer -> repository.notification.clearTimer()
            is CocoonEvent.Stopwatch -> repository.notification.clearStopwatch()
            is CocoonEvent.RingerMode -> repository.system.clearRinger()
            is CocoonEvent.Vpn -> repository.connectivity.clearVpn()
            is CocoonEvent.Clipboard -> repository.system.clearClipboard()
            is CocoonEvent.AospChip -> {}
            is CocoonEvent.Notification -> repository.notification.dismissNotification(event)
            is CocoonEvent.AppSwitch -> repository.appTracking.clear()
            is CocoonEvent.Torch -> {
                if (repository.torch.isEnabled) {
                    repository.torch.toggleTorch()
                }
                repository.torch.clear()
            }
            is CocoonEvent.BiometricUnlock -> repository.biometric.clear()
            is CocoonEvent.KeyguardIndication -> repository.clearIndicationEvent(event.indicationType)
        }
    }

    fun getTopEvent(): CocoonEvent? = _uiState.value.topEvent

    override fun collapseCocoon() {
        onCollapseRequested?.invoke()
    }

    override fun onNotificationInteraction(eventId: String) {
        autoDismissJobs[eventId]?.cancel()
        autoDismissJobs.remove(eventId)
    }

    override fun onNotificationInteractionEnd(eventId: String) {
        // Keyguard can filter out charging before the status bar panel finishes closing.
        val event = _uiState.value.events.find { it.id == eventId }
            ?: repository.system.chargingEvent.value?.takeIf { it.id == eventId }
            ?: return
        scheduleAutoDismiss(event)
    }

    override fun onNotificationAlertInteractionStart(eventId: String) {
        if (_uiState.value.notificationAlert?.id != eventId) return
        notifAlertJob?.cancel()
        notifAlertJob = null
    }

    override fun onNotificationAlertInteractionEnd(eventId: String) {
        val alert = _uiState.value.notificationAlert ?: return
        if (alert.id != eventId) return
        notifAlertJob?.cancel()
        notifAlertJob = null
        if (alert.isActiveCall() || alert.progress >= 0 || alert.isProgressIndeterminate) return
        notifAlertJob = applicationScope.launch {
            delay(NOTIF_ALERT_DURATION_MS)
            if (_uiState.value.notificationAlert?.id == eventId) dismissNotificationAlert()
        }
    }

    fun dismissNotificationAlert() {
        notifAlertJob?.cancel()
        notifAlertJob = null
        val current = _uiState.value
        if (current.notificationAlert != null) {
            _uiState.value = current.copy(notificationAlert = null)
        }
    }

    private fun shouldSuppressForDndOrRinger(notification: CocoonEvent.Notification): Boolean =
        com.android.systemui.cocoon.events.domain.NotificationAlertPolicy.shouldSuppress(
            notification,
            enabled = settings.isHeadsUpEnabled.value,
            zenMode = zenModeController.zen,
            ringerMode = audioManager.ringerMode,
        )

    private fun showNotificationAlert(
        notification: CocoonEvent.Notification,
    ) {
        if (!settings.isNotificationEventsActive()) return
        if (panelBlocking || statusBlocking || _isOnKeyguard.value) return
        if (shouldSuppressForDndOrRinger(notification)) return
        if (!notification.staysVisibleInOwnerApp() && notification.isOwnedBy(foregroundApp.value)) {
            return
        }
        val current = _uiState.value
        val existingAlert = current.notificationAlert
        if (existingAlert != null &&
            existingAlert.isActiveCall() &&
            !notification.isActiveCall()
        ) return

        val hasProgress = notification.progress >= 0 || notification.isProgressIndeterminate
        val isSameKey = existingAlert != null && existingAlert.sbn.key == notification.sbn.key

        if (isSameKey && hasProgress) {
            _uiState.value = current.copy(notificationAlert = notification)
            return
        }

        notifAlertJob?.cancel()
        _uiState.value = current.copy(notificationAlert = notification)

        if (hasProgress) return

        val duration =
            if (!notification.isActiveCall()) NOTIF_ALERT_DURATION_MS else null
        if (duration != null) {
            notifAlertJob = applicationScope.launch {
                delay(duration)
                dismissNotificationAlert()
            }
        }
    }

    override fun togglePlayPause() = repository.media.togglePlayPause()

    override fun skipNext() = repository.media.skipNext()

    override fun skipPrev() = repository.media.skipPrev()

    override fun sendCustomAction(action: String) = repository.media.sendCustomAction(action)

    override fun openMediaOutputSwitcher() = repository.media.openMediaOutputSwitcher()

    override fun disconnectBluetooth(address: String) = repository.connectivity.disconnectBluetooth(address)

    override fun openUrl(url: String) = repository.system.openUrl(url)

    override fun openMediaApp() {
        repository.media.getMediaAppIntent()?.let { activityStarter.startActivity(it, true) }
    }

    override fun seekTo(position: Long) = repository.media.seekTo(position)

    override fun setRingerMode(mode: Int) = repository.system.setRingerMode(mode)

    override fun toggleTorch() = repository.torch.toggleTorch()

    /** Keeps the touch that has just started out of the accidental-touch detection. */
    fun ignoreTouchForFalsing() = falsingInteractor.avoidGesture()

    /** A tap on one of Cocoon's buttons was meant, so the unlock screen it opens must stay. */
    private fun confirmTouch() =
        falsingInteractor.updateFalseConfidence(FalsingClassifier.Result.passed(0.6))

    /**
     * Runs a button of a notification. A button that opens something always asks for the phone to
     * be unlocked; one that does not runs on a locked phone only if [allowedWhileLocked].
     */
    fun runAction(intent: PendingIntent, allowedWhileLocked: Boolean) {
        confirmTouch()
        val send = Runnable {
            try {
                intent.send()
            } catch (e: PendingIntent.CanceledException) {
                Log.w("Cocoon", "The action is gone", e)
            }
        }
        when {
            intent.isActivity -> activityStarter.startPendingIntentDismissingKeyguard(intent)
            allowedWhileLocked || !security.isLocked -> send.run()
            else -> activityStarter.postQSRunnableDismissingKeyguard(send)
        }
    }

    override fun launchNotificationDismissingKeyguard(event: CocoonEvent.Notification) {
        confirmTouch()
        val intent = event.sbn.notification?.contentIntent ?: return
        activityStarter.startPendingIntentDismissingKeyguard(intent)
    }

    override fun setTorchLevel(level: Int) = repository.torch.setLevel(level)

    override fun setTorchLevelTemporary(level: Int) = repository.torch.setLevelTemporary(level)

    override fun copyToClipboard(text: String) = repository.system.copyToClipboard(text)

    override fun copyUriToClipboard(uri: Uri) = repository.system.copyUriToClipboard(uri)

    override fun removeClipboardItem(id: Long) = repository.system.removeClipboardItem(id)

    override fun switchToApp(taskId: Int) = repository.appTracking.switchToApp(taskId)

    fun switchToPreviousApp(event: CocoonEvent.AppSwitch) {
        val previousApp = event.previousApp ?: return
        val currentApp = event.recentApps.firstOrNull()
        if (previousApp.taskId < 0 || previousApp.taskId == currentApp?.taskId ||
            previousApp.packageName == currentApp?.packageName
        ) {
            return
        }
        repository.appTracking.switchToApp(previousApp.taskId)
    }

    override fun killApp(taskId: Int) = repository.appTracking.killApp(taskId)

    fun onPanelExpandedChanged(expanded: Boolean) {
        panelBlocking = expanded
        _isPanelExpanded.value = expanded
        if (expanded) dismissNotificationAlert()
        updateChipVisibility()
    }

    private fun updateChipVisibility() {
        val current = _uiState.value
        val shouldHide = panelBlocking || statusBlocking
        if (shouldHide && current.islandState == CocoonState.CHIP) {
            _uiState.value = current.copy(islandState = CocoonState.HIDDEN)
        } else if (!shouldHide && current.events.isNotEmpty() && current.islandState == CocoonState.HIDDEN && !current.manuallyHidden) {
            _uiState.value = current.copy(islandState = CocoonState.CHIP)
        }
    }

    private fun scheduleAutoDismiss(event: CocoonEvent, delayOverride: Long? = null) {
        if (!settings.isAnyBarEnabled()) return
        val ms = delayOverride ?: event.behavior.autoDismissMs ?: return
        val eventId = event.id
        autoDismissJobs[eventId]?.cancel()
        autoDismissJobs[eventId] =
            applicationScope.launch {
                delay(ms)
                val current = _uiState.value.events.find { it.id == eventId } ?: event
                dismissEvent(current)
            }
    }

    private fun resolveByIdOrFallback(
        pinnedId: String?,
        events: List<CocoonEvent>,
        current: CocoonUiState,
    ): Int {
        if (pinnedId != null) {
            val idx = events.indexOfFirst { it.id == pinnedId }
            if (idx >= 0) return idx
        }
        return current.pinnedEventIndex.coerceAtMost(
            (events.size - 1).coerceAtLeast(0)
        )
    }


    private fun mapIndicationType(type: Int): CocoonEvent.KeyguardIndication.IndicationType? =
        when (type) {
            KeyguardIndicationController.LISTENER_TYPE_BIOMETRIC ->
                CocoonEvent.KeyguardIndication.IndicationType.BIOMETRIC
            KeyguardIndicationController.LISTENER_TYPE_TRANSIENT ->
                CocoonEvent.KeyguardIndication.IndicationType.TRANSIENT
            KeyguardIndicationController.LISTENER_TYPE_TRUST ->
                CocoonEvent.KeyguardIndication.IndicationType.TRUST
            KeyguardIndicationController.LISTENER_TYPE_DISCLOSURE ->
                CocoonEvent.KeyguardIndication.IndicationType.DISCLOSURE
            KeyguardIndicationController.LISTENER_TYPE_OWNER_INFO ->
                CocoonEvent.KeyguardIndication.IndicationType.OWNER_INFO
            KeyguardIndicationController.LISTENER_TYPE_ALIGNMENT ->
                CocoonEvent.KeyguardIndication.IndicationType.ALIGNMENT
            KeyguardIndicationController.LISTENER_TYPE_PERSISTENT_UNLOCK ->
                CocoonEvent.KeyguardIndication.IndicationType.PERSISTENT_UNLOCK
            else -> null
        }
}

internal fun CocoonEvent.supportsCircularChip(): Boolean =
    this !is CocoonEvent.AudioRecording &&
        this !is CocoonEvent.Timer &&
        this !is CocoonEvent.Stopwatch &&
        !(this is CocoonEvent.Sports && team2Name.isNotEmpty())
