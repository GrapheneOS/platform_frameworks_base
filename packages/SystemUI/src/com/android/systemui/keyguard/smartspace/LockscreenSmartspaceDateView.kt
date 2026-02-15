package com.android.systemui.keyguard.smartspace

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.icu.util.TimeZone
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.VisibleForTesting
import androidx.core.view.isVisible
import com.android.systemui.customization.clocks.R as clocksR
import com.android.systemui.plugins.BcSmartspaceDataPlugin.TimeChangedDelegate
import com.android.systemui.res.R
import java.util.Date
import java.util.Locale

/**
 * Lockscreen date view, which also shows the Do Not Disturb status and the next alarm. This is how
 * SystemUIGoogle shows them.
 */
class LockscreenSmartspaceDateView(context: Context, attrs: AttributeSet?) :
    LockscreenSmartspaceView(context, attrs) {
    private lateinit var dndView: ImageView
    private lateinit var dateView: TextView
    private lateinit var nextAlarmGroup: View
    private lateinit var nextAlarmIconView: ImageView
    private lateinit var nextAlarmView: TextView

    private var timeChangedDelegate: TimeChangedDelegate? = null
    private var dateFormat: DateFormat? = null
    private var dateFormatLocale: Locale? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        dndView = requireViewById(R.id.smartspace_dnd)
        dateView = requireViewById(R.id.smartspace_date)
        nextAlarmGroup = requireViewById(R.id.smartspace_next_alarm_group)
        nextAlarmIconView = requireViewById(R.id.smartspace_next_alarm_icon)
        nextAlarmView = requireViewById(R.id.smartspace_next_alarm)
        updateDimensions()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        centerIconOnText(dndView, dateView)
        centerIconOnText(nextAlarmIconView, nextAlarmView)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Configuration changes aren't reported to this view while it's detached.
        updateDimensions()
        timeChangedDelegate?.register { updateDate() }
        updateDate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        timeChangedDelegate?.unregister()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // This view isn't recreated when the configuration changes.
        updateDimensions()
        updateDate()
    }

    override fun setTimeChangedDelegate(delegate: TimeChangedDelegate?) {
        timeChangedDelegate = delegate
    }

    override fun setScreenOn(screenOn: Boolean) {
        if (screenOn) {
            updateDate()
        }
    }

    override fun setDnd(image: Drawable?, description: String?) {
        dndView.setImageDrawable(image?.let { copyDrawable(it) })
        dndView.contentDescription = description
        dndView.isVisible = image != null
    }

    override fun setNextAlarm(image: Drawable?, description: String?) {
        nextAlarmIconView.setImageDrawable(image?.let { copyDrawable(it) })
        nextAlarmView.text = description
        nextAlarmView.contentDescription =
            description?.let { context.getString(R.string.accessibility_quick_settings_alarm, it) }
        nextAlarmGroup.isVisible = !description.isNullOrEmpty()
    }

    override fun onTextColorChanged(color: Int) {
        val tint = ColorStateList.valueOf(color)
        dndView.imageTintList = tint
        dateView.setTextColor(color)
        nextAlarmIconView.imageTintList = tint
        nextAlarmView.setTextColor(color)
    }

    private fun updateDimensions() {
        // The lockscreen expects the date and weather area to have this height when it's below the
        // small clock.
        minimumHeight = resources.getDimensionPixelSize(clocksR.dimen.date_weather_view_height)
        // Separates the date, the weather and the next alarm when they're in a row. There's no
        // space after the last one of them, since it would move them off-center below the large
        // clock.
        showDividers = SHOW_DIVIDER_MIDDLE
        dividerDrawable =
            GradientDrawable().apply {
                setSize(resources.getDimensionPixelSize(R.dimen.widget_icon_padding), 0)
            }
        updateIconDimensions(dndView)
        updateTextDimensions(dateView)
        updateIconDimensions(nextAlarmIconView)
        updateTextDimensions(nextAlarmView)
    }

    private fun updateDate() {
        val locale = Locale.getDefault()
        val format =
            dateFormat?.takeIf { locale == dateFormatLocale }
                ?: DateFormat.getInstanceForSkeleton(
                        context.getString(R.string.system_ui_aod_date_pattern),
                        locale,
                    )
                    .also {
                        // CAPITALIZATION_FOR_STANDALONE isn't used due to
                        // https://unicode-org.atlassian.net/browse/ICU-21631, like in
                        // KeyguardSliceProvider.
                        it.setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)
                        dateFormat = it
                        dateFormatLocale = locale
                    }
        // The format keeps using the time zone that was the default when it was created.
        format.timeZone = TimeZone.getDefault()
        val date = format.format(Date())
        if (dateView.text.toString() != date) {
            dateView.text = date
        }
    }
}
