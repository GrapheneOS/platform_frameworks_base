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
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.unit.dp
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dynamicisland.IslandPrivacyRouting
import com.android.systemui.dynamicisland.domain.interactor.DynamicIslandInteractor
import com.android.systemui.dynamicisland.domain.model.IslandLevel
import com.android.systemui.dynamicisland.domain.model.IslandUiState
import com.android.systemui.statusbar.policy.ConfigurationController
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Adds the island window while there is something to show and removes it afterwards. The window is
 * centered at the top and only as big as the island, so everything around it keeps working.
 */
@SysUISingleton
class DynamicIslandWindowController
@Inject
constructor(
    private val context: Context,
    private val interactor: DynamicIslandInteractor,
    private val configurationController: ConfigurationController,
    @Application private val scope: CoroutineScope,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var rootView: DynamicIslandRootView? = null

    fun start() {
        // The cutout moves when the screen rotates, so the window is made again
        configurationController.addCallback(
            object : ConfigurationController.ConfigurationListener {
                override fun onConfigChanged(newConfig: Configuration?) {
                    if (rootView != null) {
                        removeWindow()
                        addWindow()
                    }
                }
            }
        )
        // The rest of the status bar gives way to the island: not there, the pill, the open card
        scope.launch(Dispatchers.Main) {
            interactor.uiState
                .map {
                    when {
                        it !is IslandUiState.Showing -> IslandStatusBarEffect.GONE
                        it.level == IslandLevel.Full -> IslandStatusBarEffect.OPEN
                        else -> IslandStatusBarEffect.PILL
                    }
                }
                .distinctUntilChanged()
                .collect { IslandStatusBarEffect.setStage(it) }
        }
        scope.launch(Dispatchers.Main) {
            interactor.uiState
                .map { it is IslandUiState.Showing }
                .distinctUntilChanged()
                .collectLatest { showing ->
                    if (showing) {
                        addWindow()
                    } else {
                        // Let the island shrink back into the camera first
                        delay(EXIT_ANIMATION_MS)
                        removeWindow()
                    }
                }
        }
    }

    private fun addWindow() {
        if (rootView != null) return
        val density = context.resources.displayMetrics.density
        val bounds = windowManager.currentWindowMetrics.bounds
        val cutout = context.display?.cutout?.boundingRectTop
        // Only a camera cutout in the middle of the top edge gets room inside the island.
        val centered =
            cutout != null &&
                !cutout.isEmpty &&
                abs(cutout.centerX() - bounds.width() / 2f) < bounds.width() * 0.1f
        val cutoutWidthPx = if (centered) cutout!!.width() else 0
        val cutoutBottomPx = if (centered) cutout!!.bottom else 0

        // The island is as tall as the status bar (or as the camera, when that is taller)
        val statusBarHeightPx =
            windowManager.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars())
                .top
        val barHeightPx = maxOf(statusBarHeightPx, cutoutBottomPx, (MIN_BAR_HEIGHT_DP * density).toInt())
        val view =
            DynamicIslandRootView(
                context,
                interactor,
                cutoutWidth = (cutoutWidthPx / density).dp,
                // The card covers the camera and keeps its text below it
                cutoutBottom = (cutoutBottomPx / density).dp,
                barHeight = (barHeightPx / density).dp,
            )
        val params =
            WindowManager.LayoutParams(
                // As wide as the screen and tall enough for the opened island, so the window never
                // has to be resized while the island animates. Touches are limited to the island
                // itself in DynamicIslandRootView.
                WindowManager.LayoutParams.MATCH_PARENT,
                maxOf(barHeightPx, (WINDOW_HEIGHT_DP * density).toInt()),
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    // a touch outside the opened island closes it
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        // The island sits in the status bar row, at the top, centered
        params.y = 0
        params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        params.setTitle("DynamicIsland")
        params.setFitInsetsTypes(0)
        try {
            windowManager.addView(view, params)
            rootView = view
            IslandPrivacyRouting.setWindowShown(true)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to add the Dynamic Island window", e)
        }
    }

    private fun removeWindow() {
        val view = rootView ?: return
        rootView = null
        // Until the window is back, the status bar shows privacy use again
        IslandPrivacyRouting.setWindowShown(false)
        try {
            windowManager.removeView(view)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Unable to remove the Dynamic Island window", e)
        }
    }

    private companion object {
        const val TAG = "DynamicIsland"
        const val MIN_BAR_HEIGHT_DP = 20
        const val MIN_SEED_DP = 10
        const val WINDOW_HEIGHT_DP = 320
        const val EXIT_ANIMATION_MS = 1100L
    }
}
