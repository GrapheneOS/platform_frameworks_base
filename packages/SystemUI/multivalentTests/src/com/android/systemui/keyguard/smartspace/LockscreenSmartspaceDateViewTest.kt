package com.android.systemui.keyguard.smartspace

import android.graphics.Color
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.res.R
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private val UNSPECIFIED_MEASURE_SPEC =
    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

@SmallTest
@RunWith(AndroidJUnit4::class)
class LockscreenSmartspaceDateViewTest : SysuiTestCase() {
    private lateinit var view: LockscreenSmartspaceDateView
    private lateinit var dateGroup: View
    private lateinit var dndView: ImageView
    private lateinit var dateView: TextView
    private lateinit var nextAlarmGroup: View
    private lateinit var nextAlarmIconView: ImageView
    private lateinit var nextAlarmView: TextView

    @Before
    fun setUp() {
        // The view has to be created with the resources that the tests can override.
        context.getOrCreateTestableResources()
        view =
            LayoutInflater.from(context).inflate(R.layout.lockscreen_smartspace_date_view, null)
                as LockscreenSmartspaceDateView
        dateGroup = view.requireViewById(R.id.smartspace_date_group)
        dndView = view.requireViewById(R.id.smartspace_dnd)
        dateView = view.requireViewById(R.id.smartspace_date)
        nextAlarmGroup = view.requireViewById(R.id.smartspace_next_alarm_group)
        nextAlarmIconView = view.requireViewById(R.id.smartspace_next_alarm_icon)
        nextAlarmView = view.requireViewById(R.id.smartspace_next_alarm)
    }

    @Test
    fun setScreenOn_showsDate() {
        view.setScreenOn(true)

        assertThat(dateView.text.toString()).isNotEmpty()
    }

    @Test
    fun setDnd_showsAndHidesIcon() {
        view.setDnd(context.getDrawable(R.drawable.ic_access_alarms_big), "DND")

        assertThat(dndView.isVisible).isTrue()
        assertThat(dndView.contentDescription.toString()).isEqualTo("DND")

        view.setDnd(null, null)

        assertThat(dndView.isVisible).isFalse()
    }

    @Test
    fun setDnd_iconIsCenteredOnDate() {
        view.setDnd(context.getDrawable(R.drawable.ic_access_alarms_big), "DND")
        view.setScreenOn(true)

        view.measure(UNSPECIFIED_MEASURE_SPEC, UNSPECIFIED_MEASURE_SPEC)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

        val capitalBounds = Rect()
        dateView.paint.getTextBounds("H", 0, 1, capitalBounds)
        val textCenter = dateView.top + dateView.baseline + capitalBounds.exactCenterY()
        val iconCenter = dndView.top + dndView.translationY + dndView.height / 2f
        assertThat(iconCenter).isWithin(0.5f).of(textCenter)
    }

    @Test
    fun attachedToWindow_updatesDimensions() {
        // The configuration can change while the view is detached, which isn't reported to it.
        val iconSize = dndView.layoutParams.width + 10
        overrideResource(R.dimen.widget_icon_size, iconSize)

        view.onAttachedToWindow()

        assertThat(dndView.layoutParams.width).isEqualTo(iconSize)
        assertThat(nextAlarmIconView.layoutParams.width).isEqualTo(iconSize)
    }

    @Test
    fun setNextAlarm_showsAndHidesAlarm() {
        view.setNextAlarm(context.getDrawable(R.drawable.ic_access_alarms_big), "7:00")

        assertThat(nextAlarmGroup.isVisible).isTrue()
        assertThat(nextAlarmView.text.toString()).isEqualTo("7:00")
        assertThat(nextAlarmIconView.drawable).isNotNull()

        view.setNextAlarm(null, null)

        assertThat(nextAlarmGroup.isVisible).isFalse()
    }

    @Test
    fun dateWithoutNextAlarm_hasNoSpaceAfterIt() {
        view.setScreenOn(true)

        view.measure(UNSPECIFIED_MEASURE_SPEC, UNSPECIFIED_MEASURE_SPEC)

        // Space after the date would move it off-center below the large clock.
        assertThat(view.measuredWidth).isEqualTo(dateGroup.measuredWidth)
    }

    @Test
    fun dateWithNextAlarm_isSeparatedFromIt() {
        view.setScreenOn(true)
        view.setNextAlarm(context.getDrawable(R.drawable.ic_access_alarms_big), "7:00")

        view.measure(UNSPECIFIED_MEASURE_SPEC, UNSPECIFIED_MEASURE_SPEC)

        val space = context.resources.getDimensionPixelSize(R.dimen.widget_icon_padding)
        assertThat(view.measuredWidth)
            .isEqualTo(dateGroup.measuredWidth + space + nextAlarmGroup.measuredWidth)
    }

    @Test
    fun setDozeAmount_blendsTextColorToWhite() {
        view.setPrimaryTextColor(Color.BLACK)

        assertThat(dateView.currentTextColor).isEqualTo(Color.BLACK)
        assertThat(nextAlarmView.currentTextColor).isEqualTo(Color.BLACK)

        view.setDozeAmount(1f)

        assertThat(dateView.currentTextColor).isEqualTo(Color.WHITE)
        assertThat(nextAlarmView.currentTextColor).isEqualTo(Color.WHITE)
    }
}
