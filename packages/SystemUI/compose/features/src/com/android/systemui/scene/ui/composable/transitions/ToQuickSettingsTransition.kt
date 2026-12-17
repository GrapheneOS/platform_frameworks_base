/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.scene.ui.composable.transitions

import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import com.android.compose.animation.scene.Edge
import com.android.compose.animation.scene.TransitionBuilder
import com.android.systemui.notifications.ui.composable.Notifications
import com.android.systemui.qs.shared.ui.QuickSettings.Elements
import com.android.systemui.qs.ui.composable.QuickSettingsScene
import com.android.systemui.shade.ui.composable.Shade
import com.android.systemui.shade.ui.composable.ShadeHeader
import kotlin.time.Duration.Companion.milliseconds

/**
 * @param fromGone there is no notification panel on screen to start from, so it stays off screen,
 *   and the background isn't faded as it pours in like water (see `QsWaterGlassScrim`)
 */
fun TransitionBuilder.toQuickSettingsSceneTransition(
    durationScale: Double = 1.0,
    fromGone: Boolean = false,
) {
    spec = tween(durationMillis = (DefaultDuration * durationScale).inWholeMilliseconds.toInt())

    // The panel grows out of the top end corner and fades in as it is dragged down, and goes back
    // into it when closed
    val topEnd = Offset(1f, 0f)
    scaleDraw(ShadeHeader.Elements.ExpandedContent, PanelStartScale, PanelStartScale, topEnd)
    // From Gone the tiles appear one by one instead, which a panel wide zoom and fade would hide
    if (!fromGone) {
        scaleDraw(Elements.QuickSettingsContent, PanelStartScale, PanelStartScale, topEnd)
    }
    scaleDraw(Elements.FooterActions, PanelStartScale, PanelStartScale, topEnd)

    fractionRange(start = .1f, end = .7f) { fade(Elements.FooterActions) }
    fractionRange(start = if (fromGone) 0f else .1f, end = if (fromGone) .2f else .7f) {
        fade(Elements.QuickSettingsContent)
    }
    fractionRange(start = .3f, end = .8f) {
        fade(ShadeHeader.Elements.ExpandedContent)
        fade(ShadeHeader.Elements.AgentIcon)
        fade(ShadeHeader.Elements.Clock)
        fade(ShadeHeader.Elements.ShadeCarrierGroup)
    }

    fade(Notifications.Elements.HeadsUpPlaceholder)
    if (!fromGone) {
        fade(Shade.Elements.BackgroundScrim)
        translate(Notifications.Elements.NotificationScrim, Edge.Top, false)
    }
    translate(QuickSettingsScene.Companion.InternalScenes.Edit.rootElementKey, Edge.Top, true)

    // We need to make sure that tiles are transitioned-in in some way so that they are not visible
    // at 0% progress otherwise interruption scenarios may miss-behave
    fractionRange(end = 0.01f) { fade(Elements.QuickSettingsTiles) }
}

private val DefaultDuration = 500.milliseconds
private const val PanelStartScale = .8f
