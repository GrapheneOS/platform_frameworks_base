/*
 * Copyright (C) 2026 GraphiumOS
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

package com.android.systemui.statusbar.phone

import android.ext.settings.ExtSettings
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.android.systemui.Gefingerpoken
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Two optional status bar gestures, each behind its own switch:
 *  - brightness: dragging a finger sideways along the status bar changes the screen brightness;
 *  - quick pull-down: dragging down from the right half of the status bar opens quick settings
 *    directly, through [onQuickPullDown].
 * Everything else goes to [delegate] exactly as before.
 */
class StatusBarBrightnessSwipe(
    private val view: View,
    private val delegate: Gefingerpoken,
    private val onQuickPullDown: (() -> Unit)? = null,
) : Gefingerpoken {
    private val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop
    private val displayManager = view.context.getSystemService(DisplayManager::class.java)

    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var swiping = false
    private var startPerceived = 0f
    private var quickTracking = false
    private var pulled = false

    private fun enabled() = ExtSettings.STATUS_BAR_BRIGHTNESS_SWIPE.get(view.context)

    /**
     * "Pull-down from the status bar" (Graphium > Extra features): 1 the right half opens quick
     * settings (the left half the notifications), 2 the left half, 3 the whole bar. The older
     * quick pull-down switch counts as 1.
     */
    private fun quickPullDownMode(): Int {
        val mode = ExtSettings.QUICK_PULL_DOWN_MODE.get(view.context)
        if (mode != 0) return mode
        return if (ExtSettings.QUICK_PULL_DOWN.get(view.context)) 1 else 0
    }

    private fun opensQuickSettings(x: Float): Boolean {
        val rightHalf = (x >= view.width / 2f) != view.isLayoutRtl
        return when (quickPullDownMode()) {
            1 -> rightHalf
            2 -> !rightHalf
            3 -> true
            else -> false
        }
    }

    private fun displayId() = view.context.display?.displayId ?: Display.DEFAULT_DISPLAY

    /** Starts a gesture on ACTION_DOWN and turns it into a swipe or a pull once it moves far enough. */
    private fun detect(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swiping = false
                pulled = false
                tracking = enabled()
                downX = event.rawX
                downY = event.rawY
                quickTracking = onQuickPullDown != null && opensQuickSettings(event.x)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (quickTracking && !pulled && !swiping && dy > touchSlop && dy > abs(dx)) {
                    pulled = true
                    cancelDelegate(event)
                    onQuickPullDown?.invoke()
                }
                if (tracking && !swiping && !pulled &&
                    abs(dx) > touchSlop && abs(dx) > abs(dy) * 2) {
                    swiping = true
                    // Brightness feels even to the eye on a square-root scale.
                    startPerceived = sqrt(displayManager.getBrightness(displayId()))
                    // The shade must not stay in the middle of a gesture it saw start.
                    cancelDelegate(event)
                }
            }
        }
    }

    private fun cancelDelegate(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        delegate.onInterceptTouchEvent(cancel)
        delegate.onTouchEvent(cancel)
        cancel.recycle()
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        detect(event)
        val mine = swiping || pulled
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL) {
            tracking = false
            quickTracking = false
        }
        return mine || delegate.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // No child took the gesture, so the events arrive here without passing through
        // onInterceptTouchEvent: run the detection here too.
        if (!swiping && !pulled && event.actionMasked != MotionEvent.ACTION_DOWN) {
            detect(event)
        }
        if (pulled) {
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL) {
                pulled = false
                quickTracking = false
            }
            return true
        }
        if (!swiping) {
            val handled = delegate.onTouchEvent(event)
            // Keep receiving the gesture while one of ours may still start from it.
            val keep = event.actionMasked != MotionEvent.ACTION_UP &&
                event.actionMasked != MotionEvent.ACTION_CANCEL && (tracking || quickTracking)
            if (!keep && (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL)) {
                tracking = false
                quickTracking = false
            }
            return handled || keep
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val width = max(1, view.width)
                val perceived = min(1f, max(MIN_PERCEIVED, startPerceived + (event.rawX - downX) / width))
                displayManager.setBrightness(displayId(), perceived * perceived)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                swiping = false
                tracking = false
                quickTracking = false
            }
        }
        return true
    }

    /** Lets every event through: used where the status bar's own content handles its touches. */
    object PassThrough : Gefingerpoken {
        override fun onInterceptTouchEvent(event: MotionEvent) = false

        // Matches the view's behaviour without a handler: it eats the gesture unless the
        // status bar scrolls to top on tap.
        override fun onTouchEvent(event: MotionEvent) = !android.view.flags.Flags.scrollToTop()
    }

    private companion object {
        /** The lowest setting a swipe can reach, so the screen cannot be swiped to black. */
        const val MIN_PERCEIVED = 0.05f
    }
}
