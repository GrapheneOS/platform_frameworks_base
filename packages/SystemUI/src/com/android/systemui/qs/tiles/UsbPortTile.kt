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

package com.android.systemui.qs.tiles

import android.content.Context
import android.content.Intent
import android.ext.settings.UsbPortSecurity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.service.quicksettings.Tile
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.android.internal.logging.MetricsLogger
import com.android.systemui.animation.Expandable
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.plugins.qs.QSTile
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.qs.QSHost
import com.android.systemui.qs.QsEventLogger
import com.android.systemui.qs.logging.QSLogger
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.res.R
import com.android.systemui.statusbar.StatusBarState
import com.android.systemui.statusbar.phone.SystemUIDialog
import javax.inject.Inject

/**
 * The mode of the USB-C port. A click turns data on, or back to the protected mode it was in. A
 * long press opens a dialog with all modes and the timer which turns data off again.
 *
 * Every change asks for the device to be unlocked, and opening the port up more asks for the screen
 * lock, also when the device is unlocked.
 */
class UsbPortTile
@Inject
constructor(
    host: QSHost,
    uiEventLogger: QsEventLogger,
    @Background backgroundLooper: Looper,
    @Main mainHandler: Handler,
    falsingManager: FalsingManager,
    metricsLogger: MetricsLogger,
    private val barState: StatusBarStateController,
    activityStarter: ActivityStarter,
    qsLogger: QSLogger,
    private val dialogFactory: SystemUIDialog.Factory,
) :
    QSTileImpl<QSTile.State>(
        host,
        uiEventLogger,
        backgroundLooper,
        mainHandler,
        falsingManager,
        metricsLogger,
        barState,
        activityStarter,
        qsLogger,
    ) {
    private var isListening = false
    private val refresh = Runnable { refreshState() }
    private val stateListener = Runnable { refreshState() }

    override fun newTileState(): QSTile.State = QSTile.State()

    override fun isAvailable(): Boolean = UsbPortState.isSupported(mContext)

    override fun handleSetListening(listening: Boolean) {
        super.handleSetListening(listening)
        if (listening == isListening) return
        isListening = listening
        if (listening) {
            UsbPortState.addListener(stateListener)
            UsbPortState.acquire(mContext)
        } else {
            UsbPortState.removeListener(stateListener)
            UsbPortState.release(mContext)
            mHandler.removeCallbacks(refresh)
        }
    }

    override fun handleClick(expandable: Expandable?) {
        select(UsbPortState.clickTarget(mContext))
    }

    /**
     * Switches to [mode], once the device is unlocked, and for a mode that opens the port up more
     * also once the screen lock was confirmed. Only the owner may.
     */
    fun select(mode: Int) {
        if (host.userId != UserHandle.USER_SYSTEM) return
        val current = UsbPortState.read(mContext)
        if (mode == current) return
        val wasLocked = barState.state != StatusBarState.SHADE
        mActivityStarter.postQSRunnableDismissingKeyguard {
            if (UsbPortState.opensMore(current, mode) && !wasLocked) {
                // Unlocking was the confirmation when the device was locked
                mContext.startActivityAsUser(
                    Intent(mContext, UsbPortConfirmActivity::class.java)
                        .putExtra(UsbPortConfirmActivity.EXTRA_MODE, mode)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    UserHandle.SYSTEM,
                )
            } else {
                UsbPortState.apply(mContext, mode)
            }
        }
    }

    override fun handleLongClick(expandable: Expandable?) {
        if (host.userId != UserHandle.USER_SYSTEM) return
        mActivityStarter.postQSRunnableDismissingKeyguard { mUiHandler.post { showDialog() } }
    }

    override fun getLongClickIntent(): Intent =
        Intent("android.settings.USB_PORT_SECURITY").setPackage("com.android.settings")

    override fun getTileLabel(): CharSequence = mContext.getString(R.string.qs_usb_port_label)

    override fun handleUpdateState(state: QSTile.State, arg: Any?) {
        val mode = UsbPortState.read(mContext)
        val left = UsbPortState.millisLeft()
        val name =
            if (UsbPortState.hasPending) {
                mContext.getString(R.string.qs_usb_port_switching)
            } else {
                mContext.getString(nameOf(mode))
            }
        state.label = tileLabel
        state.secondaryLabel =
            if (left > 0 && !UsbPortState.hasPending) "$name · ${DateUtils.formatElapsedTime(left / 1000)}"
            else name
        state.contentDescription = "${state.label}, ${state.secondaryLabel}"
        state.stateDescription = state.secondaryLabel
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_usb)
        // Like the other tiles: lit while data is on, the color of the mode is in the indicator
        state.state =
            if (mode == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) Tile.STATE_ACTIVE
            else Tile.STATE_INACTIVE

        mHandler.removeCallbacks(refresh)
        if (isListening && left > 0) {
            mHandler.postDelayed(refresh, 1000)
        }
    }

    private fun showDialog() {
        val dialog = dialogFactory.create()
        val context = dialog.context
        val dp = context.resources.displayMetrics.density
        fun px(value: Int) = (value * dp).toInt()
        fun color(id: Int) = context.getColor(id)

        val tiles = mutableMapOf<Int, TextView>()
        val chips = mutableMapOf<Int, TextView>()

        fun shape(fill: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
            GradientDrawable().apply {
                setColor(fill)
                cornerRadius = px(radius).toFloat()
                if (stroke != Color.TRANSPARENT) setStroke(px(2), stroke)
            }

        fun section(title: Int) =
            TextView(context).apply {
                setText(title)
                textSize = 14f
                setTextColor(color(com.android.internal.R.color.materialColorPrimary))
                setPadding(px(4), px(16), 0, px(8))
            }

        // The state that is set now, with its summary, above the modes
        val currentName =
            TextView(context).apply {
                textSize = 20f
                setTextColor(color(com.android.internal.R.color.materialColorOnSurface))
            }
        val currentSummary =
            TextView(context).apply {
                textSize = 13f
                setTextColor(color(com.android.internal.R.color.materialColorOnSurfaceVariant))
            }
        val currentTimer =
            TextView(context).apply {
                textSize = 13f
                setTextColor(color(com.android.internal.R.color.materialColorPrimary))
            }
        val currentDot = View(context)
        val header =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(16), px(14), px(16), px(14))
                background =
                    shape(color(com.android.internal.R.color.materialColorSurfaceContainerHigh), 20)
                addView(
                    currentDot,
                    LinearLayout.LayoutParams(px(14), px(14)).apply { marginEnd = px(14) },
                )
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(currentName)
                        addView(currentSummary)
                        addView(currentTimer)
                    },
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
            }

        val content =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(20), px(4), px(20), px(24))
                addView(header, LinearLayout.LayoutParams(-1, -2))
                addView(section(R.string.qs_usb_port_modes_title))
            }

        /** Puts [views] in two equal columns. A last one on its own fills the line. */
        fun addInTwoColumns(views: List<View>) {
            views.chunked(2).forEach { pair ->
                val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEach {
                    line.addView(
                        it,
                        // As tall as the highest one of the line, so that a long title fits
                        LinearLayout.LayoutParams(0, -1, if (pair.size == 1) 2f else 1f).apply {
                            marginStart = px(3)
                            marginEnd = px(3)
                        },
                    )
                }
                content.addView(
                    line,
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) },
                )
            }
        }

        // The modes: only the title, two to a line
        addInTwoColumns(
            MODES.map { mode ->
                TextView(context).apply {
                    setText(titleOf(mode))
                    textSize = 14f
                    gravity = Gravity.CENTER
                    minHeight = px(60)
                    setPadding(px(12), px(10), px(12), px(10))
                    setLineSpacing(0f, 1.1f)
                    setOnClickListener { select(mode) }
                    tiles[mode] = this
                }
            }
        )

        // The timer: its own part, with two columns
        content.addView(section(R.string.qs_usb_port_timer_title))
        val current = UsbPortState.timeout(context)
        // The value picked in Settings stays available, even if it isn't one of these
        val choices = (TIMEOUT_MINUTES.map { it * 60_000 } + current).distinct().sorted()
        addInTwoColumns(
            choices.map { millis ->
                TextView(context).apply {
                    text =
                        if (millis == 0) context.getString(R.string.qs_usb_port_timer_never)
                        else context.getString(R.string.qs_usb_port_timer_minutes, millis / 60_000)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    minHeight = px(48)
                    setOnClickListener {
                        if (isEnabled) UsbPortState.setTimeout(context, millis)
                    }
                    chips[millis] = this
                }
            }
        )

        // Draws what is set now. Runs again at every change, also one made in Settings
        fun render() {
            val mode = UsbPortState.read(context)
            val pending = if (UsbPortState.hasPending) UsbPortState.pending else mode
            val left = UsbPortState.millisLeft()

            currentDot.background = shape(riskColor(pending), 7)
            currentName.text =
                if (UsbPortState.hasPending) context.getString(R.string.qs_usb_port_switching)
                else context.getString(nameOf(mode))
            val timeoutMs = UsbPortState.timeout(context)
            currentSummary.text =
                if (pending == UsbPortSecurity.MODE_ALL_PORTS_ENABLED && timeoutMs > 0) {
                    context.getString(R.string.qs_usb_port_on_summary_timer, timeoutMs / 60_000)
                } else {
                    context.getString(summaryOf(pending))
                }
            currentTimer.text =
                if (left > 0 && !UsbPortState.hasPending) {
                    context.getString(
                        R.string.qs_usb_port_timer_left,
                        DateUtils.formatElapsedTime(left / 1000),
                    )
                } else {
                    ""
                }
            currentTimer.visibility = if (currentTimer.text.isEmpty()) View.GONE else View.VISIBLE

            tiles.forEach { (m, tile) ->
                val selected = m == pending
                tile.background =
                    shape(
                        color(
                            if (selected) com.android.internal.R.color.materialColorSecondaryContainer
                            else com.android.internal.R.color.materialColorSurfaceContainerHigh
                        ),
                        16,
                        if (selected) riskColor(m) else Color.TRANSPARENT,
                    )
                tile.setTextColor(
                    color(
                        if (selected) com.android.internal.R.color.materialColorOnSecondaryContainer
                        else com.android.internal.R.color.materialColorOnSurface
                    )
                )
            }
            // The timer is for data that is on: it can be picked only then
            val timerEnabled = pending == UsbPortSecurity.MODE_ALL_PORTS_ENABLED
            val timeout = timeoutMs
            chips.forEach { (millis, chip) ->
                chip.isEnabled = timerEnabled
                chip.alpha = if (timerEnabled) 1f else 0.4f
                val selected = millis == timeout
                chip.background =
                    shape(
                        color(
                            if (selected) com.android.internal.R.color.materialColorPrimary
                            else com.android.internal.R.color.materialColorSurfaceContainerHigh
                        ),
                        24,
                    )
                chip.setTextColor(
                    color(
                        if (selected) com.android.internal.R.color.materialColorOnPrimary
                        else com.android.internal.R.color.materialColorOnSurface
                    )
                )
            }
        }

        val listener = Runnable { render() }
        val tick =
            object : Runnable {
                override fun run() {
                    render()
                    header.postDelayed(this, 1000)
                }
            }
        dialog.setTitle(R.string.qs_usb_port_label)
        dialog.setView(
            ScrollView(context).apply {
                isFillViewport = true
                addView(content)
            }
        )
        dialog.setPositiveButton(R.string.qs_usb_port_done, null)
        dialog.setOnDismissListener {
            header.removeCallbacks(tick)
            UsbPortState.removeListener(listener)
            UsbPortState.release(context)
        }
        UsbPortState.acquire(context)
        UsbPortState.addListener(listener)
        dialog.show()
        tick.run()
    }

    companion object {
        const val TILE_SPEC = "usb_port"

        /** From the safest to the most open one. */
        val MODES =
            listOf(
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED,
                UsbPortSecurity.MODE_CHARGING_ONLY,
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED,
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU,
                UsbPortSecurity.MODE_ALL_PORTS_ENABLED,
            )

        private val TIMEOUT_MINUTES = listOf(0, 5, 15, 60)

        fun nameOf(mode: Int): Int =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> R.string.qs_usb_port_off
                UsbPortSecurity.MODE_CHARGING_ONLY -> R.string.qs_usb_port_charging
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED -> R.string.qs_usb_port_locked
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU ->
                    R.string.qs_usb_port_locked_afu
                else -> R.string.qs_usb_port_on
            }

        /** A few words for the footer of Quick Settings, when the port was switched to [mode]. */
        fun feedbackOf(mode: Int): Int =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> R.string.qs_usb_port_feedback_off
                UsbPortSecurity.MODE_CHARGING_ONLY -> R.string.qs_usb_port_feedback_charging
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED ->
                    R.string.qs_usb_port_feedback_locked
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU ->
                    R.string.qs_usb_port_feedback_locked_afu
                else -> R.string.qs_usb_port_feedback_on
            }

        /** The title of the tile of a mode in the dialog. */
        fun titleOf(mode: Int): Int =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> R.string.qs_usb_port_off_title
                UsbPortSecurity.MODE_CHARGING_ONLY -> R.string.qs_usb_port_charging_title
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED -> R.string.qs_usb_port_locked_title
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU ->
                    R.string.qs_usb_port_locked_afu_title
                else -> R.string.qs_usb_port_on_title
            }

        fun summaryOf(mode: Int): Int =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> R.string.qs_usb_port_off_summary
                UsbPortSecurity.MODE_CHARGING_ONLY -> R.string.qs_usb_port_charging_summary
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED ->
                    R.string.qs_usb_port_locked_summary
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU ->
                    R.string.qs_usb_port_locked_afu_summary
                else -> R.string.qs_usb_port_on_summary
            }

        /** The indicator color of a mode, the warmer the more the port is exposed. */
        fun riskColor(mode: Int): Int =
            when (mode) {
                UsbPortSecurity.MODE_ALL_PORTS_DISABLED -> 0xFF1E8E3E.toInt()
                UsbPortSecurity.MODE_CHARGING_ONLY -> 0xFF7CB342.toInt()
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED -> 0xFFF9A825.toInt()
                UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU -> 0xFFEF6C00.toInt()
                else -> 0xFFD93025.toInt()
            }
    }
}
