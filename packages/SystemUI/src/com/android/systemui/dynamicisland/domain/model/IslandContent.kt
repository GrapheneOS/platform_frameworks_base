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

package com.android.systemui.dynamicisland.domain.model

import android.graphics.drawable.Drawable
import com.android.systemui.dynamicisland.data.repository.IslandSourceType

/** A button in the expanded island. */
/** The animation an island content can carry. */
enum class IslandAnimation {
    None,
    /** Bars that move like a music equalizer, while media plays. */
    Music,
    /** A wave that fills the island up to the battery level, while charging. */
    Charging,
    /** A softly pulsing green dot, during a call. */
    Pulse,
    /** Expanding wireless signal arcs (Wi-Fi, Hotspot, Bluetooth). */
    SignalWave,
    /** Glowing security pulse ring (VPN, Lockdown). */
    ShieldPulse,
    /** Warm glowing light rays radiating outward (Flashlight). */
    FlashBeam,
    /** Calming animated crescent-moon glow (Do Not Disturb). */
    DndMoon,
    /** Pulsing low-battery gauge with warning glow (Low battery). */
    LowBatteryAlert,
    /** Pulsing recording/privacy beacon (Screen recording, Camera/Mic). */
    RecordingDot,
    /** Spring-drawn animated checkmark burst (OTP/verification code, quick confirmations). */
    CheckBurst,
}

/**
 * Whether this animation visually communicates the event's status in the compact pill so redundant
 * short subtitle text (like "On", "Connected", "0 devices") can be omitted for a cleaner pill.
 */
fun IslandAnimation.replacesTrailingText(): Boolean =
    when (this) {
        IslandAnimation.SignalWave,
        IslandAnimation.ShieldPulse,
        IslandAnimation.FlashBeam,
        IslandAnimation.DndMoon,
        IslandAnimation.LowBatteryAlert,
        IslandAnimation.CheckBurst -> true
        else -> false
    }

/** How an action button looks: green for answering, red for declining and hanging up. */
enum class IslandActionStyle {
    Neutral,
    Positive,
    Negative,
}

data class IslandAction(
    val label: CharSequence,
    val icon: Drawable?,
    val style: IslandActionStyle = IslandActionStyle.Neutral,
    /** Whether tapping this action collapses the expanded card afterwards. */
    val collapseOnClick: Boolean = true,
    val onClick: () -> Unit,
)

/** One thing the Dynamic Island can show, supplied by an [IslandSource]. */
data class IslandContent(
    /** Stable key; the same activity must always use the same key. */
    val key: String,
    val source: IslandSourceType,
    /** Higher shows first. */
    val priority: Int,
    val title: CharSequence,
    val subtitle: CharSequence? = null,
    val icon: Drawable? = null,
    /** A second, smaller icon after [icon]: the app behind a privacy indicator or call audio route. */
    val badge: Drawable? = null,
    /** Whether [badge] is a monochrome glyph that should take the island tint color. */
    val badgeIsMonochrome: Boolean = false,
    /** Whether [icon] is a one-color glyph that should take the island's text color; app icons are not. */
    val iconIsMonochrome: Boolean = true,
    /** [android.os.SystemClock.elapsedRealtime] based time for a running timer, or null. */
    val chronometerBase: Long? = null,
    /** Whether [chronometerBase] is a time to count down to (timers) or up from (calls). */
    val countDown: Boolean = false,
    /** 0..1 for a progress bar in the expanded island, or null. */
    val progress: Float? = null,
    val actions: List<IslandAction> = emptyList(),
    /** Shows even when this source's switch is off (the preview in Settings). */
    val ignoreSourceSwitch: Boolean = false,
    /** Opens the app behind this content. */
    val onTap: (() -> Unit)? = null,
    /** What the small pill shows on the right instead of the start of the subtitle ("42%"). */
    val shortLabel: String? = null,
    /** A moving picture that shows what is going on: music bars, a charging wave. */
    val animation: IslandAnimation = IslandAnimation.None,
    /** Runs for long: after showing as the pill for a while, the island narrows to [IslandLevel.Minimal]. */
    val longRunning: Boolean = false,
    /**
     * A short event (a connection, the charger, lockdown, a code): shown for this long, one at a
     * time in order of priority, then it goes. 0 for content that shows as long as it lasts.
     */
    val transientMs: Long = 0L,
    /**
     * When something is due ([android.os.SystemClock.elapsedRealtime] based): an alarm, a timer,
     * the USB-C port turning off. It shows more often as the time comes close, see
     * DynamicIslandInteractor.
     */
    val dueAt: Long? = null,
    /** Opens fully by itself and stays open while it is on top (an incoming call). */
    val opensFully: Boolean = false,
    /** Optional ARGB semantic tint color for monochrome icons and progress indicators. */
    val accentColor: Int? = null,
    /** Media playback duration in ms (> 0 enables timestamps / interactive seek bar). */
    val durationMs: Long = 0L,
    /** Media playback position in ms at [playbackPositionUpdatedAt]. */
    val positionMs: Long = 0L,
    /** [android.os.SystemClock.elapsedRealtime] when [positionMs] was captured. */
    val playbackPositionUpdatedAt: Long = 0L,
    /** Called with target position in ms when the user drags/taps the media seek bar. */
    val onSeekTo: ((Long) -> Unit)? = null,
)

/** How much of the island is open. */
enum class IslandLevel {
    /** The small pill around the camera. */
    Compact,
    /** Grown to the size of its content, shown for a moment when something new starts. */
    Peek,
    /** The whole card, after a tap. */
    Full,
    /**
     * Narrow: only the app icon and the activity (music bars), for something that runs for long
     * (music, a video). It leaves more of the status bar free.
     */
    Minimal,
}

/** What the island window shows. */
sealed interface IslandUiState {
    data object Hidden : IslandUiState

    data class Showing(
        val primary: IslandContent,
        /** Lower priority contents running at the same time. */
        val others: List<IslandContent>,
        val level: IslandLevel,
        /** Which of all running activities [primary] is, counting from 0, in the order shown. */
        val position: Int = 0,
    ) : IslandUiState
}
