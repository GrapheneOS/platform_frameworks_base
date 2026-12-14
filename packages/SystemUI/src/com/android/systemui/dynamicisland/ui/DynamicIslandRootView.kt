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

package com.android.systemui.dynamicisland.ui

import android.content.Context
import android.graphics.Region
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.systemui.dynamicisland.IslandOccupancy
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import com.android.compose.theme.PlatformTheme
import com.android.systemui.compose.ComposeInitializer
import com.android.systemui.dynamicisland.domain.interactor.DynamicIslandInteractor
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandUiState

/** The view of the island window; hosts the Compose UI. */
class DynamicIslandRootView(
    context: Context,
    private val interactor: DynamicIslandInteractor,
    cutoutWidth: Dp,
    cutoutBottom: Dp,
    barHeight: Dp,
) : FrameLayout(context) {

    /**
     * Glass: the screen behind the island is blurred. A plain view under the Compose UI carries a
     * background blur drawable and follows the island's shape. Where the system has no background
     * blur (some emulators), the island is only more opaque.
     */
    private val blurLayer = View(context)
    private var blurDrawable: BackgroundBlurDrawable? = null
    private val blurSupported =
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    private val glassAlpha = if (blurSupported) GLASS_ALPHA_BLUR else GLASS_ALPHA_NO_BLUR

    init {
        addView(blurLayer, LayoutParams(0, 0))
        addView(
            ComposeView(context).apply {
                setContent {
                    // The island follows the system theme: dark in dark theme, light in light theme
                    PlatformTheme(isDarkTheme = isSystemInDarkTheme()) {
                        val state by interactor.uiState.collectAsState()
                        // Keep the last content while the island shrinks back into the camera
                        var last by remember { mutableStateOf<IslandUiState.Showing?>(null) }
                        (state as? IslandUiState.Showing)?.let { last = it }
                        val shown = last
                        val appearance by interactor.appearance.collectAsState()
                        // Something new was added: it comes out of the island as a drop for a while
                        var drop by remember { mutableStateOf<IslandContent?>(null) }
                        LaunchedEffect(Unit) { interactor.newItems.collect { drop = it } }
                        LaunchedEffect(drop) {
                            if (drop != null) {
                                delay(3200)
                                drop = null
                            }
                        }
                        // The island grows out of the camera and goes back into it by itself
                        if (shown != null) {
                            DynamicIsland(
                                state = shown,
                                visible = state is IslandUiState.Showing,
                                cutoutWidth = cutoutWidth,
                                cutoutBottom = cutoutBottom,
                                glassAlpha = glassAlpha,
                                barHeight = barHeight,
                                appearance = appearance,
                                drop = drop,
                                onTap = interactor::onTap,
                                onOpen = {
                                    shown.primary.onTap?.invoke()
                                    interactor.collapse()
                                },
                                onCollapse = interactor::collapse,
                                onSwipeUp = interactor::onSwipeUp,
                                onCycle = interactor::cycle,
                                onBoundsChanged = { bounds ->
                                    // Only the island takes touches, not the strip around it
                                    viewRootImpl?.setTouchableRegion(Region(bounds))
                                    // and the status bar hides what the island covers
                                    IslandOccupancy.set(if (state is IslandUiState.Showing) bounds else null)
                                    // and the glass behind it follows it
                                    updateBlur(bounds)
                                },
                            )
                        }
                    }
                }
            }
        )
    }

    /** A touch outside the island, outside its touchable region, closes the opened island. */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_OUTSIDE) {
            interactor.collapseIfOpen()
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun updateBlur(bounds: android.graphics.Rect) {
        val drawable = blurDrawable ?: return
        val lp = blurLayer.layoutParams as LayoutParams
        if (lp.leftMargin != bounds.left || lp.topMargin != bounds.top ||
            lp.width != bounds.width() || lp.height != bounds.height()
        ) {
            lp.leftMargin = bounds.left
            lp.topMargin = bounds.top
            lp.width = bounds.width()
            lp.height = bounds.height()
            blurLayer.layoutParams = lp
        }
        // A pill is round at the ends, the card has the card's corners
        val cardCorner = interactor.appearance.value.cornerDp * resources.displayMetrics.density
        drawable.setCornerRadius(minOf(cardCorner, bounds.height() / 2f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (blurSupported) {
            blurDrawable =
                viewRootImpl?.createBackgroundBlurDrawable()?.apply {
                    setBlurRadius((GLASS_BLUR_DP * resources.displayMetrics.density).toInt())
                    setColor(android.graphics.Color.TRANSPARENT)
                }
            blurLayer.background = blurDrawable
        }
        ComposeInitializer.onAttachedToWindow(this)
    }

    override fun onDetachedFromWindow() {
        IslandOccupancy.set(null)
        blurLayer.background = null
        blurDrawable = null
        super.onDetachedFromWindow()
        ComposeInitializer.onDetachedFromWindow(this)
    }

    private companion object {
        /** How much of the island's color shows: less where the background is blurred. */
        const val GLASS_ALPHA_BLUR = 0.62f
        const val GLASS_ALPHA_NO_BLUR = 0.88f
        const val GLASS_BLUR_DP = 24
    }
}
