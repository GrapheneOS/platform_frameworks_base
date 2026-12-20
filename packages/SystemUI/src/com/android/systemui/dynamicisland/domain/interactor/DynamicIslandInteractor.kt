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

package com.android.systemui.dynamicisland.domain.interactor

import com.android.systemui.cocoon.CocoonLockscreenState
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import android.os.SystemClock
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dynamicisland.data.repository.DynamicIslandSettingsRepository
import com.android.systemui.dynamicisland.data.repository.IslandAppearance
import com.android.systemui.dynamicisland.IslandPrivacyRouting
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandLevel
import com.android.systemui.dynamicisland.domain.model.IslandUiState
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.statusbar.policy.KeyguardStateController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Decides what the Dynamic Island shows: all sources the user turned on, highest priority first,
 * collapsed or expanded.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class DynamicIslandInteractor
@Inject
constructor(
    private val settings: DynamicIslandSettingsRepository,
    private val sources: Set<@JvmSuppressWildcards IslandSource>,
    private val powerInteractor: PowerInteractor,
    private val keyguardStateController: KeyguardStateController,
    @Background private val scope: CoroutineScope,
    private val cocoonState: CocoonLockscreenState? = null,
) {
    private val level = MutableStateFlow(IslandLevel.Compact)

    private val sourceSwitches =
        combine(IslandSourceType.entries.map { settings.isSourceEnabled(it) }) { values ->
            IslandSourceType.entries.zip(values).filter { it.second }.map { it.first }.toSet()
        }

    /** Whether the lock screen is up and locked with a PIN, pattern or password. */
    private val onSecureKeyguard: Flow<Boolean> =
        callbackFlow {
                val callback =
                    object : KeyguardStateController.Callback {
                        override fun onKeyguardShowingChanged() {
                            trySend(keyguardStateController.isShowing && keyguardStateController.isMethodSecure)
                        }
                    }
                keyguardStateController.addCallback(callback)
                trySend(keyguardStateController.isShowing && keyguardStateController.isMethodSecure)
                awaitClose { keyguardStateController.removeCallback(callback) }
            }
            .distinctUntilChanged()

    /** Whether the lock screen is up. */
    private val onKeyguard: Flow<Boolean> =
        callbackFlow {
                val callback =
                    object : KeyguardStateController.Callback {
                        override fun onKeyguardShowingChanged() {
                            trySend(keyguardStateController.isShowing)
                        }
                    }
                keyguardStateController.addCallback(callback)
                trySend(keyguardStateController.isShowing)
                awaitClose { keyguardStateController.removeCallback(callback) }
            }
            .distinctUntilChanged()

    private val allContents: StateFlow<List<IslandContent>> =
        settings.isEnabled
            .flatMapLatest { enabled ->
                if (!enabled || sources.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(sources.map { it.content }) { lists -> lists.flatMap { it } }
                }
            }
            .combine(sourceSwitches) { contents, allowed ->
                contents.filter { it.ignoreSourceSwitch || it.source in allowed }.sortedByDescending { it.priority }
            }
            // With Cocoon on, the lock screen shows events in its pill only. The island keeps the
            // recording and privacy indicators there.
            .combine(
                combine(onKeyguard, cocoonState?.enabled ?: flowOf(false)) { keyguard, cocoon ->
                    keyguard && cocoon
                }
            ) { contents, inCocoon ->
                if (inCocoon) contents.filter { it.source == IslandSourceType.PRIVACY_RECORDING }
                else contents
            }
            // What a notification says can be private, so it stays off a locked lock screen
            .combine(onSecureKeyguard) { contents, locked ->
                if (locked) contents.filterNot { it.source == IslandSourceType.NOTIFICATIONS } else contents
            }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The master switch and the source switches, kept up to date for [showsInsteadOfHeadsUp]. */
    private val headsUpPolicy: StateFlow<Pair<Boolean, Set<IslandSourceType>>> =
        combine(settings.isEnabled, sourceSwitches) { enabled, allowed -> enabled to allowed }
            .stateIn(scope, SharingStarted.Eagerly, false to emptySet())

    /**
     * Whether the island shows content of this type right now, so a heads-up notification for it
     * would only show the same thing twice. A locked lock screen keeps the heads-up for
     * notifications, since the island hides them there.
     */
    fun showsInsteadOfHeadsUp(type: IslandSourceType): Boolean {
        val (enabled, allowed) = headsUpPolicy.value
        if (!enabled || type !in allowed) return false
        if (type == IslandSourceType.NOTIFICATIONS &&
            keyguardStateController.isShowing &&
            keyguardStateController.isMethodSecure
        ) {
            return false
        }
        return true
    }

    /** How the island looks and moves, from Settings. */
    val appearance: StateFlow<IslandAppearance> =
        settings.appearance.stateIn(scope, SharingStarted.Eagerly, IslandAppearance())

    /** The activity the user swiped to; null means the most important one. */
    private val selectedKey = MutableStateFlow<String?>(null)

    private val newItemEvents = MutableSharedFlow<IslandContent>(extraBufferCapacity = 4)

    /**
     * Something that was not there before, while the island was already showing something: it
     * comes out of the island as a small drop on the right.
     */
    val newItems: SharedFlow<IslandContent> = newItemEvents

    /*
     * When things show. Content that lasts (music, a call, privacy use) shows all the time. Short
     * events ([IslandContent.transientMs]) show one at a time, the most important first, the
     * others wait; a more important one that comes in takes the place of a less important one,
     * which shows again afterwards. Something due ([IslandContent.dueAt]) shows when it starts,
     * and then more often as its time comes close:
     *   30 seconds or less left: all the time, with the time counting down
     *   up to 3 minutes: for a moment every 30 seconds
     *   up to 10 minutes: every minute
     *   up to 30 minutes: every 10 minutes
     *   more: not until then
     */
    private val shownState = MutableStateFlow<List<IslandContent>>(emptyList())
    private val shown: StateFlow<List<IslandContent>> = shownState
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val firstSeen = mutableMapOf<String, Long>()
    private val arrival = mutableMapOf<String, Long>()
    private var arrivals = 0L
    private val doneShort = mutableSetOf<String>()
    private val dismissRequests = Channel<String>(Channel.UNLIMITED)
    private var head: String? = null
    private var headUntil = 0L
    @Volatile private var userTransientMs = 4_000L
    @Volatile private var screenInteractive = true

    private suspend fun runScheduler() = coroutineScope {
        var latest = allContents.value
        launch {
            allContents.collect {
                latest = it
                wake.trySend(Unit)
            }
        }
        launch {
            level.collect { wake.trySend(Unit) }
        }
        launch {
            settings.transientMs.collect {
                userTransientMs = it
                wake.trySend(Unit)
            }
        }
        launch {
            powerInteractor.isInteractive.collect { interactive ->
                screenInteractive = interactive
                wake.trySend(Unit)
            }
        }
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val next = schedule(latest, now)
            withTimeoutOrNull((next - now).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)) { wake.receive() }
        }
    }

    /** Works out what shows now; returns when that changes next. */
    private fun schedule(list: List<IslandContent>, now: Long): Long {
        val keys = list.map { it.key }.toSet()
        firstSeen.keys.retainAll(keys)
        arrival.keys.retainAll(keys)
        doneShort.retainAll(keys)
        for (c in list) {
            if (c.key !in arrival) {
                arrival[c.key] = arrivals++
                firstSeen[c.key] = now
            }
        }
        var next = Long.MAX_VALUE
        val visible = mutableListOf<IslandContent>()
        for (c in list) {
            val due = c.dueAt
            when {
                c.transientMs > 0 -> {}
                due == null -> visible += c
                else -> {
                    // shown when it starts, then at the steps for the time left
                    val sinceStart = now - (firstSeen[c.key] ?: now)
                    val (atStep, change) = reflection(due - now)
                    if (atStep || sinceStart < REFLECT_MS) visible += c
                    if (sinceStart < REFLECT_MS) next = minOf(next, now + REFLECT_MS - sinceStart)
                    if (change != null) next = minOf(next, now + change)
                }
            }
        }
        // Drain any user swipe-up dismiss requests safely on the scheduler coroutine.
        while (true) {
            val key = dismissRequests.tryReceive().getOrNull() ?: break
            doneShort += key
            if (head == key) head = null
        }
        // Short events, one at a time
        val pending =
            list.filter { it.transientMs > 0 && it.key !in doneShort }
                .sortedWith(compareByDescending<IslandContent> { it.priority }.thenBy { arrival[it.key] })
        val current = head?.let { k -> list.firstOrNull { it.key == k } }
        val cardOpen = level.value == IslandLevel.Full
        if (!screenInteractive) {
            // Pause transient countdown while the screen is off so alerts aren't missed before wake.
            if (current != null) {
                headUntil = maxOf(headUntil, now + userTransientMs)
            }
        } else {
            when {
                current == null -> head = null
                cardOpen -> {
                    // Keep an explicitly opened transient card alive until the user closes it or
                    // FULL_TIMEOUT_MS collapses it, so action buttons don't vanish mid-tap.
                    headUntil = maxOf(headUntil, now + 1_500L)
                }
                now >= headUntil -> {
                    doneShort += current.key
                    head = null
                }
                // something more important came in: it goes first, this one shows again later
                pending.firstOrNull()?.let { it.key != current.key && it.priority > current.priority } == true ->
                    head = null
            }
            if (head == null) {
                pending.firstOrNull { it.key !in doneShort }?.let {
                    head = it.key
                    headUntil = now + userTransientMs
                }
            }
        }
        head?.let { k ->
            list.firstOrNull { it.key == k }?.let { visible += it }
            if (screenInteractive) next = minOf(next, headUntil)
        }
        shownState.value = visible.sortedByDescending { it.priority }
        return next
    }

    /** For something due in [remainingMs]: whether it shows now, and in how many ms that changes. */
    private fun reflection(remainingMs: Long): Pair<Boolean, Long?> {
        if (remainingMs <= 0) return false to null
        if (remainingMs <= CONTINUOUS_MS) return true to remainingMs
        val interval =
            when {
                remainingMs <= 3 * MINUTE_MS -> 30_000L
                remainingMs <= 10 * MINUTE_MS -> MINUTE_MS
                remainingMs <= 30 * MINUTE_MS -> 10 * MINUTE_MS
                else -> return false to remainingMs - 30 * MINUTE_MS
            }
        // A step is when the time left reaches a whole number of intervals: show for a moment then
        val untilStep = remainingMs % interval
        val sinceStep = interval - untilStep
        return if (sinceStep < REFLECT_MS) true to (REFLECT_MS - sinceStep) else false to untilStep
    }

    /** What the island window should show. */
    val uiState: StateFlow<IslandUiState> =
        combine(shown, level, powerInteractor.isInteractive, selectedKey) {
                contents,
                openLevel,
                interactive,
                selected ->
                // The one the user swiped to, or else the most important one
                val index = contents.indexOfFirst { it.key == selected }.coerceAtLeast(0)
                val primary = contents.getOrNull(index)
                // Nothing to show on a dark screen
                if (primary == null || !interactive) {
                    IslandUiState.Hidden
                } else {
                    IslandUiState.Showing(
                        primary,
                        contents.filterIndexed { i, _ -> i != index },
                        openLevel,
                        position = index,
                    )
                }
            }
            .stateIn(scope, SharingStarted.Eagerly, IslandUiState.Hidden)

    init {
        scope.launch { runScheduler() }
        // Privacy indicators move from beside the battery into the island while it shows them
        scope.launch {
            headsUpPolicy.collect { (enabled, allowed) ->
                IslandPrivacyRouting.setEnabled(enabled && IslandSourceType.PRIVACY_RECORDING in allowed)
            }
        }
        scope.launch {
            var previous: Set<String> = emptySet()
            shown.collect { list ->
                if (previous.isNotEmpty()) {
                    list.filter { it.key !in previous }.forEach { newItemEvents.tryEmit(it) }
                }
                previous = list.map { it.key }.toSet()
            }
        }
        // Something new starts: open up to its size for a moment, then back to the small pill.
        scope.launch {
            shown
                .map { it.firstOrNull() }
                .distinctUntilChangedBy { it?.key }
                // The most important activity changed (a call came in): back to showing it
                .onEach { selectedKey.value = null }
                // An incoming call opens fully at once, for its buttons
                .collect { level.value = if (it?.opensFully == true) IslandLevel.Full else IslandLevel.Compact }
        }
        // Something that runs for long (music, a call, a download) narrows to the minimal island
        // after a while as the pill. Watched on the level and on the front activity together, so
        // it also starts when that activity arrives while the island is already a pill.
        scope.launch {
            combine(
                    level,
                    shown.map { it.firstOrNull()?.takeIf { c -> c.longRunning }?.key }.distinctUntilChanged(),
                ) { current, longRunningKey -> current to longRunningKey }
                .collectLatest { (current, longRunningKey) ->
                    if (current == IslandLevel.Compact && longRunningKey != null) {
                        delay(MINIMAL_AFTER_MS)
                        level.value = IslandLevel.Minimal
                    }
                }
        }
        scope.launch {
            level.collectLatest { current ->
                when (current) {
                    IslandLevel.Peek -> {
                        delay(PEEK_MS)
                        level.value = IslandLevel.Compact
                    }
                    IslandLevel.Full -> {
                        // A ringing call stays open until it is answered or declined
                        if (shown.value.firstOrNull()?.opensFully != true) {
                            delay(FULL_TIMEOUT_MS)
                            level.value = IslandLevel.Compact
                        }
                    }
                    IslandLevel.Compact -> {}
                    IslandLevel.Minimal -> {}
                }
            }
        }
    }

    /** A tap on the island: open it fully, or close it if it is already fully open. */
    fun onTap() {
        level.value = if (level.value == IslandLevel.Full) IslandLevel.Compact else IslandLevel.Full
    }

    fun toggleExpanded() = onTap()

    /** A swipe on the island: shows the next ([delta] 1) or previous (-1) running activity. */
    fun cycle(delta: Int) {
        val list = shown.value
        if (list.size < 2) return
        val current = list.indexOfFirst { it.key == selectedKey.value }.coerceAtLeast(0)
        selectedKey.value = list[(current + delta + list.size) % list.size].key
    }

    /** A touch outside the island: closes it if it is fully open. */
    fun collapseIfOpen() {
        if (level.value == IslandLevel.Full) level.value = IslandLevel.Compact
    }

    fun collapse() {
        level.value = IslandLevel.Compact
    }

    /**
     * Swipe-up gesture on the island: collapses an expanded card, or dismisses a compact transient
     * alert early.
     */
    fun onSwipeUp() {
        if (level.value == IslandLevel.Full) {
            level.value = IslandLevel.Compact
            return
        }
        val active =
            (uiState.value as? IslandUiState.Showing)?.primary ?: shown.value.firstOrNull() ?: return
        if (active.transientMs > 0) {
            dismissRequests.trySend(active.key)
            wake.trySend(Unit)
        }
    }

    fun expand() {
        level.value = IslandLevel.Full
    }

    fun peek() {
        level.value = IslandLevel.Peek
    }

    private companion object {
        const val PEEK_MS = 3_500L
        const val FULL_TIMEOUT_MS = 8_000L
        const val MINIMAL_AFTER_MS = 5_000L
        const val MINUTE_MS = 60_000L
        // All the time, counting down, from this much left
        const val CONTINUOUS_MS = 30_000L
        // How long something due shows at each step
        const val REFLECT_MS = 4_000L
        const val MIN_WAIT_MS = 50L
        const val MAX_WAIT_MS = 10 * 60_000L
    }
}
