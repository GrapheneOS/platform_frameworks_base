package com.android.systemui.dynamicbar.domain

import android.app.Notification
import android.media.AudioManager
import android.net.Uri
import com.android.systemui.dynamicbar.data.IslandEventRepository
import com.android.systemui.dynamicbar.events.data.ForegroundApp
import com.android.systemui.dynamicbar.events.data.observeForegroundApp
import com.android.systemui.dynamicbar.events.model.IslandEvent
import com.android.systemui.dynamicbar.events.model.IslandEventOwner
import com.android.systemui.dynamicbar.model.IslandState
import com.android.systemui.dynamicbar.model.IslandUiState
import com.android.systemui.dynamicbar.events.model.RecordingState
import com.android.systemui.dynamicbar.shared.IslandActions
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
class DynamicBarInteractor
@Inject
constructor(
    @Application private val applicationScope: CoroutineScope,
    private val repository: IslandEventRepository,
    val settings: DynamicBarSettings,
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
) : IslandActions {
    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()
    private val _keyguardArrivals = MutableSharedFlow<Set<String>>(extraBufferCapacity = 8)
    val keyguardArrivals: SharedFlow<Set<String>> = _keyguardArrivals.asSharedFlow()
    private var eventsBuiltForKeyguard = false
    override val chargerReadings = repository.system.chargerReadings

    private val _lockscreenPrivacyTick = MutableStateFlow(0)
    private val foregroundApp = MutableStateFlow<ForegroundApp?>(null)

    private fun IslandEvent.isOwnedBy(app: ForegroundApp?): Boolean =
        app != null && owner?.matches(app.packageName, app.userId) == true

    private fun IslandEvent.staysVisibleInOwnerApp(): Boolean =
        when (this) {
            is IslandEvent.Call -> callType == "Phone:incoming"
            is IslandEvent.Alarm -> isRinging
            is IslandEvent.Notification -> isActiveCall()
            else -> false
        }

    private val autoDismissJobs = ConcurrentHashMap<String, Job>()
    @Volatile private var notifAlertJob: Job? = null

    private val dismissedEventIds = MutableStateFlow<Set<String>>(emptySet())
    private val _closeTargetOwners = MutableStateFlow<Map<IslandEventOwner, Boolean>>(emptyMap())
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
        private const val TAG = "DynamicBarInteractor"
        private const val NOTIF_ALERT_DURATION_MS = 4500L

        private fun IslandEvent.Notification.isActiveCall(): Boolean {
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
                        state.events.any { it is IslandEvent.Media && it.isPlaying && it.duration > 0L }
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
            if (indicationType == IslandEvent.KeyguardIndication.IndicationType.BIOMETRIC &&
                !settings.isKeyguardBiometricUnlockEventsActive()) {
                return@addIndicationListener
            }
            if (text != null && text.isNotEmpty()) {
                val event = IslandEvent.KeyguardIndication(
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
                    _uiState.value = IslandUiState()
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
                        (if (kg && event is IslandEvent.Media) pillEnabled
                        else (if (kg) kgEnabled else enabled) && settings.isEventEnabled(event, kg))
                }
                Triple(enabledEvents, kg, app)
            }.collect { (rawEvents, onKeyguard, app) ->
                _closeTargetOwners.value =
                    if (onKeyguard) emptyMap()
                    else buildMap {
                        for (event in rawEvents) {
                            val owner = event.owner ?: continue
                            if (event !is IslandEvent.Notification && !event.staysVisibleInOwnerApp()) {
                                putIfAbsent(owner, event.supportsCircularChip())
                            }
                        }
                    }
                val events = rawEvents.mapNotNull { e ->
                    if (!onKeyguard && e is IslandEvent.Notification) return@mapNotNull null
                    if (!onKeyguard && !e.staysVisibleInOwnerApp() && e.isOwnedBy(app)) {
                        return@mapNotNull null
                    }
                    if (onKeyguard && e is IslandEvent.Charging) return@mapNotNull null
                    if (onKeyguard && e is IslandEvent.AppSwitch) return@mapNotNull null
                    if (!onKeyguard && e is IslandEvent.KeyguardIndication) return@mapNotNull null
                    e
                }

                val current = _uiState.value

                val hasNewEvents = events.any { e -> current.events.none { it.id == e.id } }
                if (hasNewEvents && onKeyguard && eventsBuiltForKeyguard) {
                    val currentIds = current.events.mapTo(HashSet()) { it.id }
                    val arrivals = events.mapNotNullTo(HashSet()) { e ->
                        e.id.takeIf {
                            it !in currentIds &&
                                (e !is IslandEvent.KeyguardIndication ||
                                    e.behavior.autoDismissMs != null)
                        }
                    }
                    if (arrivals.isNotEmpty()) _keyguardArrivals.tryEmit(arrivals)
                }
                eventsBuiltForKeyguard = onKeyguard

                val userInitiatedRefresh =
                    events.any { e ->
                        e is IslandEvent.Torch &&
                            current.events.firstOrNull { it.id == e.id }?.let { it != e } == true
                    }

                val hasSignificantChange =
                    !hasNewEvents &&
                        events.any { e ->
                            val old =
                                current.events.firstOrNull { it.id == e.id } ?: return@any false
                            when {
                                e is IslandEvent.Media && old is IslandEvent.Media ->
                                    e.track != old.track || e.artist != old.artist
                                e is IslandEvent.Notification && old is IslandEvent.Notification ->
                                    e.title != old.title || e.text != old.text ||
                                        e.senderName != old.senderName
                                else -> false
                            }
                        }

                val newState =
                    when {
                        events.isEmpty() -> IslandState.HIDDEN
                        panelBlocking || statusBlocking -> IslandState.HIDDEN
                        else -> IslandState.CHIP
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
                                        e is IslandEvent.Media && old is IslandEvent.Media ->
                                            e.track != old.track || e.artist != old.artist
                                        e is IslandEvent.Notification && old is IslandEvent.Notification ->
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
                    IslandUiState(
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

    override fun dismissEvent(event: IslandEvent) {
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
                    if (updatedEvents.isEmpty()) IslandState.HIDDEN else current.islandState,
            )

        when (event) {
            is IslandEvent.AudioRecording -> repository.notification.clearAudioRecording()
            is IslandEvent.Sports -> {
                repository.smartspace.clearSportsEvent(event.key)
                repository.notification.clearSportsEvent(event.key)
            }
            is IslandEvent.NowPlaying -> {}
            is IslandEvent.PromotedOngoing ->
                repository.notification.clearPromotedOngoing(event.sbn.key)
            is IslandEvent.Media -> repository.media.clear()
            is IslandEvent.Bluetooth -> repository.connectivity.clearBluetooth()
            is IslandEvent.Hotspot -> repository.connectivity.clearHotspot()
            is IslandEvent.Charging -> repository.system.clearCharging()
            is IslandEvent.Alarm -> repository.notification.clearAlarm()
            is IslandEvent.Call -> repository.notification.clearCall(event.sbn.key)
            is IslandEvent.Timer -> repository.notification.clearTimer()
            is IslandEvent.Stopwatch -> repository.notification.clearStopwatch()
            is IslandEvent.RingerMode -> repository.system.clearRinger()
            is IslandEvent.Vpn -> repository.connectivity.clearVpn()
            is IslandEvent.Clipboard -> repository.system.clearClipboard()
            is IslandEvent.AospChip -> {}
            is IslandEvent.Notification -> repository.notification.dismissNotification(event)
            is IslandEvent.AppSwitch -> repository.appTracking.clear()
            is IslandEvent.Torch -> {
                if (repository.torch.isEnabled) {
                    repository.torch.toggleTorch()
                }
                repository.torch.clear()
            }
            is IslandEvent.BiometricUnlock -> repository.biometric.clear()
            is IslandEvent.KeyguardIndication -> repository.clearIndicationEvent(event.indicationType)
        }
    }

    fun getTopEvent(): IslandEvent? = _uiState.value.topEvent

    override fun collapseIsland() {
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

    private fun shouldSuppressForDndOrRinger(notification: IslandEvent.Notification): Boolean =
        com.android.systemui.dynamicbar.events.domain.NotificationAlertPolicy.shouldSuppress(
            notification,
            enabled = settings.isHeadsUpEnabled.value,
            zenMode = zenModeController.zen,
            ringerMode = audioManager.ringerMode,
        )

    private fun showNotificationAlert(
        notification: IslandEvent.Notification,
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

    override fun launchNotificationDismissingKeyguard(event: IslandEvent.Notification) {
        val intent = event.sbn.notification?.contentIntent ?: return
        activityStarter.startPendingIntentDismissingKeyguard(intent)
    }

    override fun setTorchLevel(level: Int) = repository.torch.setLevel(level)

    override fun setTorchLevelTemporary(level: Int) = repository.torch.setLevelTemporary(level)

    override fun copyToClipboard(text: String) = repository.system.copyToClipboard(text)

    override fun copyUriToClipboard(uri: Uri) = repository.system.copyUriToClipboard(uri)

    override fun removeClipboardItem(id: Long) = repository.system.removeClipboardItem(id)

    override fun switchToApp(taskId: Int) = repository.appTracking.switchToApp(taskId)

    fun switchToPreviousApp(event: IslandEvent.AppSwitch) {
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
        if (shouldHide && current.islandState == IslandState.CHIP) {
            _uiState.value = current.copy(islandState = IslandState.HIDDEN)
        } else if (!shouldHide && current.events.isNotEmpty() && current.islandState == IslandState.HIDDEN && !current.manuallyHidden) {
            _uiState.value = current.copy(islandState = IslandState.CHIP)
        }
    }

    private fun scheduleAutoDismiss(event: IslandEvent, delayOverride: Long? = null) {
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
        events: List<IslandEvent>,
        current: IslandUiState,
    ): Int {
        if (pinnedId != null) {
            val idx = events.indexOfFirst { it.id == pinnedId }
            if (idx >= 0) return idx
        }
        return current.pinnedEventIndex.coerceAtMost(
            (events.size - 1).coerceAtLeast(0)
        )
    }


    private fun mapIndicationType(type: Int): IslandEvent.KeyguardIndication.IndicationType? =
        when (type) {
            KeyguardIndicationController.LISTENER_TYPE_BIOMETRIC ->
                IslandEvent.KeyguardIndication.IndicationType.BIOMETRIC
            KeyguardIndicationController.LISTENER_TYPE_TRANSIENT ->
                IslandEvent.KeyguardIndication.IndicationType.TRANSIENT
            KeyguardIndicationController.LISTENER_TYPE_TRUST ->
                IslandEvent.KeyguardIndication.IndicationType.TRUST
            KeyguardIndicationController.LISTENER_TYPE_DISCLOSURE ->
                IslandEvent.KeyguardIndication.IndicationType.DISCLOSURE
            KeyguardIndicationController.LISTENER_TYPE_OWNER_INFO ->
                IslandEvent.KeyguardIndication.IndicationType.OWNER_INFO
            KeyguardIndicationController.LISTENER_TYPE_ALIGNMENT ->
                IslandEvent.KeyguardIndication.IndicationType.ALIGNMENT
            KeyguardIndicationController.LISTENER_TYPE_PERSISTENT_UNLOCK ->
                IslandEvent.KeyguardIndication.IndicationType.PERSISTENT_UNLOCK
            else -> null
        }
}

internal fun IslandEvent.supportsCircularChip(): Boolean =
    this !is IslandEvent.AudioRecording &&
        this !is IslandEvent.Timer &&
        this !is IslandEvent.Stopwatch &&
        !(this is IslandEvent.Sports && team2Name.isNotEmpty())
