/*
 * Copyright (C) 2026 Lunaris AOSP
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

package com.android.systemui.dynamicbar.ui

import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import com.android.systemui.dynamicbar.domain.DynamicBarInteractor
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.dynamicbar.events.model.IslandEvent
import java.util.concurrent.CopyOnWriteArraySet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

fun IslandEvent.hasAssociatedLockscreenNotification(): Boolean = when (this) {
    is IslandEvent.Media,
    is IslandEvent.Notification,
    is IslandEvent.Call,
    is IslandEvent.AudioRecording,
    is IslandEvent.Timer,
    is IslandEvent.Stopwatch,
    is IslandEvent.Alarm,
    is IslandEvent.PromotedOngoing,
    is IslandEvent.Sports,
    is IslandEvent.NowPlaying,
    is IslandEvent.AospChip -> true

    is IslandEvent.Torch,
    is IslandEvent.Bluetooth,
    is IslandEvent.Hotspot,
    is IslandEvent.Vpn,
    is IslandEvent.Clipboard,
    is IslandEvent.RingerMode,
    is IslandEvent.Charging,
    is IslandEvent.BiometricUnlock,
    is IslandEvent.AppSwitch,
    is IslandEvent.KeyguardIndication -> false
}

@SysUISingleton
class DynamicBarColorOsController
@Inject
constructor(
    @Application applicationScope: CoroutineScope,
    @Main private val mainHandler: Handler,
    private val interactor: DynamicBarInteractor,
    private val keyguardExpansion: DynamicBarKeyguardExpansion,
) {
    fun interface Listener {
        fun onColorOsStateChanged(
            active: Boolean,
            revealed: Boolean,
            hideNotificationsOnly: Boolean,
        )
    }

    private val pillAnchorRect = RectF()
    private val anchorLock = Any()

    val isModeActive: StateFlow<Boolean> =
        combine(
            interactor.settings.isKeyguardEnabled,
            interactor.settings.isKeyguardColorOsStyleEnabled,
        ) { keyguardEnabled, colorOsEnabled ->
            keyguardEnabled && colorOsEnabled
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    val isHideNotificationsWithoutColorOsActive: StateFlow<Boolean> =
        combine(
            interactor.settings.isKeyguardEnabled,
            interactor.settings.isKeyguardColorOsStyleEnabled,
            interactor.settings.keyguardDisabledEventTypes,
        ) { keyguardEnabled, colorOsEnabled, disabledTypes ->
            keyguardEnabled && !colorOsEnabled && "notification" !in disabledTypes
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    private val _isRevealed = MutableStateFlow(false)
    val isRevealed: StateFlow<Boolean> = _isRevealed.asStateFlow()

    private val hasRevealableEvents: StateFlow<Boolean> =
        combine(
            interactor.uiState,
            interactor.settings.isKeyguardMusicPillEnabled,
        ) { state, musicPillEnabled ->
            !state.manuallyHidden &&
                state.events.any { event ->
                    event.hasAssociatedLockscreenNotification() &&
                        (musicPillEnabled || event !is IslandEvent.Media)
                }
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    private val hasRevealablePill: StateFlow<Boolean> =
        combine(
            interactor.uiState.map { it.shouldShow }.distinctUntilChanged(),
            hasRevealableEvents,
        ) { shouldShow, hasEvents ->
            shouldShow && hasEvents
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    private val shadeClosedForNotifications: Flow<Boolean> =
        combine(
            interactor.qsExpansion.map { it > 0f }.distinctUntilChanged(),
            interactor.isPanelExpanded,
        ) { qsOpen, panelExpanded ->
            !qsOpen && !panelExpanded
        }
            .distinctUntilChanged()

    private val isHidingNotificationsOnly: StateFlow<Boolean> =
        combine(
            isHideNotificationsWithoutColorOsActive,
            interactor.isOnKeyguard,
            shadeClosedForNotifications,
        ) { modeActive, onKg, closed ->
            modeActive && onKg && closed
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    private val stackGatingState: StateFlow<Triple<Boolean, Boolean, Boolean>> = run {
        val lockscreenOrAod =
            combine(
                isModeActive,
                interactor.isOnKeyguard,
            ) { modeActive, onKg ->
                modeActive && onKg
            }
        val shadeClosed =
            combine(
                shadeClosedForNotifications,
                keyguardExpansion.isExpanded,
            ) { closed, kgExpanded ->
                closed && !kgExpanded
            }
        combine(
            lockscreenOrAod,
            shadeClosed,
            hasRevealableEvents,
            _isRevealed,
            isHidingNotificationsOnly,
        ) { onKg, closed, hasEvents, revealed, hideNotifsOnly ->
            val active = onKg && closed && (hasEvents || revealed)
            val effectiveRevealed = active && revealed
            val effectiveHideNotifsOnly = !active && hideNotifsOnly
            Triple(active, effectiveRevealed, effectiveHideNotifsOnly)
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, Triple(false, false, false))
    }

    /**
     * True while ColorOS mode is keeping lockscreen media (and notifications) tucked behind the
     * pill (including across doze/AOD so large clock does not flicker on screen wake).
     */
    val isHidingClockMedia: StateFlow<Boolean> = run {
        val lockscreenOrAod =
            combine(
                isModeActive,
                interactor.isOnKeyguard,
            ) { modeActive, onKg ->
                modeActive && onKg
            }
        val shadeClosed =
            combine(
                shadeClosedForNotifications,
                keyguardExpansion.isExpanded,
            ) { closed, kgExpanded ->
                closed && !kgExpanded
            }
        combine(
            lockscreenOrAod,
            shadeClosed,
            hasRevealableEvents,
            _isRevealed,
        ) { onKg, closed, hasEvents, revealed ->
            onKg && closed && hasEvents && !revealed
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)
    }

    /**
     * True while lockscreen notifications are hidden for the Dynamic Bar pill (either tucked
     * behind the ColorOS pill or suppressed when ColorOS animation is off).
     */
    val isHidingClockNotifications: StateFlow<Boolean> =
        combine(
            isHidingClockMedia,
            isHidingNotificationsOnly,
        ) { hidingColorOs, hidingNotifsOnly ->
            hidingColorOs || hidingNotifsOnly
        }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    init {
        INSTANCE = this
        val (initActive, initRevealed, initHideNotifsOnly) = stackGatingState.value
        notifyListeners(initActive, initRevealed, initHideNotifsOnly)

        combine(
            isModeActive,
            interactor.isOnKeyguard,
            interactor.isDozing,
            interactor.dozeAmount.map { it > 0f }.distinctUntilChanged(),
            interactor.isBouncerShowing,
        ) { modeActive, onKeyguard, dozing, dozeAmt, bouncer ->
            modeActive && onKeyguard && !dozing && !dozeAmt && !bouncer
        }
            .distinctUntilChanged()
            .onEach { canStayRevealed ->
                if (!canStayRevealed) collapse()
            }
            .launchIn(applicationScope)

        combine(
            interactor.qsExpansion.map { it > 0f }.distinctUntilChanged(),
            interactor.isPanelExpanded,
            keyguardExpansion.isExpanded,
            hasRevealablePill,
        ) { qsOpen, panelExpanded, kgExpanded, hasPill ->
            !qsOpen && !panelExpanded && !kgExpanded && hasPill
        }
            .distinctUntilChanged()
            .onEach { canStayRevealed ->
                if (!canStayRevealed) collapse()
            }
            .launchIn(applicationScope)

        stackGatingState
            .onEach { (active, revealed, hideNotifsOnly) ->
                if (!active) updateMediaBlurFraction(1f)
                notifyListeners(active, revealed, hideNotifsOnly)
            }
            .launchIn(applicationScope)

        combine(
            isHidingClockNotifications,
            isHidingClockMedia,
        ) { hidingNotifs, hidingMedia ->
            hidingNotifs to hidingMedia
        }
            .distinctUntilChanged()
            .onEach { (hidingNotifs, hidingMedia) ->
                _hidingClockNotificationsStatic.value = hidingNotifs
                _hidingClockMediaStatic.value = hidingMedia
                notifyClockListeners(hidingNotifs)
            }
            .launchIn(applicationScope)
    }

    fun isStackGatingActive(): Boolean = stackGatingState.value.first

    fun isStackRevealed(): Boolean = stackGatingState.value.second

    fun shouldUseColorOsRevealFor(event: IslandEvent): Boolean =
        isModeActive.value && event.hasAssociatedLockscreenNotification()

    fun reveal() {
        if (!isModeActive.value ||
            !interactor.isOnKeyguard.value ||
            interactor.isDozing.value ||
            interactor.dozeAmount.value > 0f ||
            interactor.isBouncerShowing.value ||
            interactor.isPanelExpanded.value ||
            interactor.qsExpansion.value > 0f
        ) {
            return
        }
        if (keyguardExpansion.isExpanded.value) {
            keyguardExpansion.collapse()
        }
        _isRevealed.value = true
    }

    fun collapse() {
        if (_isRevealed.value) {
            _isRevealed.value = false
        }
    }

    fun toggleReveal() {
        if (_isRevealed.value) collapse() else reveal()
    }

    fun updatePillAnchorRect(left: Float, top: Float, right: Float, bottom: Float) {
        if (right <= left || bottom <= top) return
        synchronized(anchorLock) {
            pillAnchorRect.set(left, top, right, bottom)
        }
    }

    fun getPillAnchorRect(out: RectF): Boolean {
        synchronized(anchorLock) {
            if (pillAnchorRect.isEmpty) return false
            out.set(pillAnchorRect)
            return true
        }
    }

    fun addListener(listener: Listener) {
        staticListeners.add(listener)
        val (active, revealed, hideNotifsOnly) = stackGatingState.value
        postToMain { listener.onColorOsStateChanged(active, revealed, hideNotifsOnly) }
    }

    fun removeListener(listener: Listener) {
        staticListeners.remove(listener)
    }

    private fun notifyListeners(
        active: Boolean,
        revealed: Boolean,
        hideNotificationsOnly: Boolean,
    ) {
        postToMain {
            for (listener in staticListeners) {
                listener.onColorOsStateChanged(active, revealed, hideNotificationsOnly)
            }
        }
    }

    private fun notifyClockListeners(hiding: Boolean) {
        postToMain {
            for (listener in clockListeners) {
                listener.onClockNotificationHidingChanged(hiding)
            }
        }
    }

    private fun postToMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    fun interface ClockListener {
        fun onClockNotificationHidingChanged(hiding: Boolean)
    }

    companion object {
        @Volatile
        private var INSTANCE: DynamicBarColorOsController? = null

        private val staticListeners = CopyOnWriteArraySet<Listener>()
        private val clockListeners = CopyOnWriteArraySet<ClockListener>()
        private val _hidingClockNotificationsStatic = MutableStateFlow(false)
        private val _hidingClockMediaStatic = MutableStateFlow(false)
        private val _mediaBlurFractionStatic = MutableStateFlow(1f)

        val hidingClockNotificationsFlow: StateFlow<Boolean> =
            _hidingClockNotificationsStatic.asStateFlow()

        val hidingClockMediaFlow: StateFlow<Boolean> =
            _hidingClockMediaStatic.asStateFlow()

        val mediaBlurFractionFlow: StateFlow<Float> =
            _mediaBlurFractionStatic.asStateFlow()

        @JvmStatic
        fun updateMediaBlurFraction(fraction: Float) {
            val clamped = fraction.coerceIn(0f, 1f)
            val current = _mediaBlurFractionStatic.value
            if (kotlin.math.abs(current - clamped) < 0.005f &&
                !((clamped == 0f || clamped == 1f) && current != clamped)
            ) {
                return
            }
            _mediaBlurFractionStatic.value = clamped
        }

        @JvmStatic
        fun getOrNull(): DynamicBarColorOsController? = INSTANCE

        @JvmStatic
        fun isHidingClockNotificationsStatic(): Boolean = _hidingClockNotificationsStatic.value

        @JvmStatic
        fun isHidingClockMediaStatic(): Boolean = _hidingClockMediaStatic.value

        @JvmStatic
        fun registerListener(listener: Listener) {
            staticListeners.add(listener)
            INSTANCE?.let { controller ->
                val (active, revealed, hideNotifsOnly) = controller.stackGatingState.value
                controller.postToMain {
                    listener.onColorOsStateChanged(active, revealed, hideNotifsOnly)
                }
            }
        }

        @JvmStatic
        fun unregisterListener(listener: Listener) {
            staticListeners.remove(listener)
        }

        @JvmStatic
        fun registerClockListener(listener: ClockListener) {
            clockListeners.add(listener)
            val hiding = _hidingClockNotificationsStatic.value
            INSTANCE?.postToMain { listener.onClockNotificationHidingChanged(hiding) }
        }

        @JvmStatic
        fun unregisterClockListener(listener: ClockListener) {
            clockListeners.remove(listener)
        }
    }
}
