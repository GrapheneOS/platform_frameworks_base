package com.android.systemui.scene.ui.composable.transitions

import com.android.compose.animation.Easings
import com.android.compose.animation.scene.TransitionBuilder
import com.android.compose.animation.scene.UserActionDistance
import com.android.systemui.notifications.ui.composable.Notifications

fun TransitionBuilder.goneToQuickSettingsTransition(durationScale: Double = 1.0) {
    toQuickSettingsSceneTransition(durationScale = durationScale, fromGone = true)
    // The panel is fully open after a short pull, so it doesn't linger half way
    distance = UserActionDistance { fromContent, _, _ ->
        checkNotNull(fromContent.targetSize()).height * OpenPullFraction
    }

    // In transitions from scenes that already contain notifications (e.g. Lockscreen -> QS or
    // Shade -> QS), StackPlaceholder is present in both scenes and animates smoothly.
    // However, in Gone -> QS, StackPlaceholder is not present in the Gone scene. We explicitly
    // fade it in here so it doesn't abruptly snap to visible when the transition starts.
    fractionRange(start = .1f, easing = Easings.Legacy) {
        fade(Notifications.Elements.StackPlaceholder)
    }
}

private const val OpenPullFraction = .35f
