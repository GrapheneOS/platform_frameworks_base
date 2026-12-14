/*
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

package com.android.systemui.common.ui.view

import android.content.Context
import android.view.GestureDetector
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.hypot

/** Recognizes two completed taps without taking ownership of the touch stream. */
internal class DoubleTapToSleepGesture(private val context: Context) {
    private val configuration = ViewConfiguration.get(context)
    private var detector: GestureDetector? = null
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var firstDownTime = 0L

    var isSingleTapUp = false
        private set

    var isDoubleTapUp = false
        private set

    fun reset() {
        detector = null
        isSingleTapUp = false
        isDoubleTapUp = false
    }

    fun onTouchEvent(event: MotionEvent) {
        isSingleTapUp = false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downTime = event.eventTime
            downX = event.x
            downY = event.y
            if (detector == null) {
                detector =
                    GestureDetector(
                        context,
                        object : GestureDetector.SimpleOnGestureListener() {
                            override fun onSingleTapUp(e: MotionEvent): Boolean {
                                isSingleTapUp = true
                                return false
                            }

                            override fun onDoubleTap(e: MotionEvent): Boolean {
                                firstDownTime = e.eventTime
                                return false
                            }

                            override fun onDoubleTapEvent(e: MotionEvent) =
                                e.actionMasked == MotionEvent.ACTION_UP &&
                                    e.eventTime - firstDownTime <= configuration.doubleTapTimeoutMillis
                        },
                    ).apply { setIsLongpressEnabled(false) }
            }
        }

        // GestureDetector recognizes a double tap on the second down, before it can
        // distinguish a tap from a drag or a long press on that contact.
        if (
            event.actionMasked == MotionEvent.ACTION_CANCEL ||
                event.pointerCount != 1 ||
                !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) ||
                event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                event.eventTime - downTime >= configuration.longPressTimeoutMillis ||
                movedBeyondSlop(event.x, event.y) ||
                (0 until event.historySize).any {
                    movedBeyondSlop(event.getHistoricalX(it), event.getHistoricalY(it))
                }
        ) {
            reset()
            return
        }
        isDoubleTapUp = detector?.onTouchEvent(event) == true
    }

    private fun movedBeyondSlop(x: Float, y: Float) =
        hypot(x - downX, y - downY) > configuration.scaledTouchSlop
}
