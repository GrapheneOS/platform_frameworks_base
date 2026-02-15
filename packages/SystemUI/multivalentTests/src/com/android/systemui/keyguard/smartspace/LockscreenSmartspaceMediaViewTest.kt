package com.android.systemui.keyguard.smartspace

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.content.ComponentName
import android.graphics.drawable.Icon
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
class LockscreenSmartspaceMediaViewTest : SysuiTestCase() {
    private lateinit var view: LockscreenSmartspaceMediaView
    private lateinit var titleView: TextView
    private lateinit var artistGroup: View
    private lateinit var iconView: ImageView
    private lateinit var artistView: TextView

    @Before
    fun setUp() {
        // The view has to be created with the resources that the tests can override.
        context.getOrCreateTestableResources()
        view =
            LayoutInflater.from(context).inflate(R.layout.lockscreen_smartspace_media_view, null)
                as LockscreenSmartspaceMediaView
        titleView = view.requireViewById(R.id.smartspace_media_title)
        artistGroup = view.requireViewById(R.id.smartspace_media_artist_group)
        iconView = view.requireViewById(R.id.smartspace_media_icon)
        artistView = view.requireViewById(R.id.smartspace_media_artist)
        view.setDozeAmount(1f)
    }

    @Test
    fun setMediaTarget_showsTitleAndArtist() {
        view.setMediaTarget(createTarget("Title", "Artist"))

        assertThat(titleView.isVisible).isTrue()
        assertThat(titleView.text.toString()).isEqualTo("Title")
        assertThat(artistGroup.isVisible).isTrue()
        assertThat(artistView.text.toString()).isEqualTo("Artist")
        assertThat(iconView.isVisible).isFalse()
    }

    @Test
    fun setMediaTarget_withIcon_showsIcon() {
        view.setMediaTarget(
            createTarget(
                "Title",
                "Artist",
                Icon.createWithResource(context, R.drawable.ic_access_alarms_big),
            )
        )

        assertThat(iconView.isVisible).isTrue()
        assertThat(iconView.drawable).isNotNull()
    }

    @Test
    fun setMediaTarget_withoutArtist_hidesArtist() {
        view.setMediaTarget(createTarget("Title", null))

        assertThat(titleView.isVisible).isTrue()
        assertThat(artistGroup.isVisible).isFalse()
    }

    @Test
    fun setMediaTarget_null_hidesMedia() {
        view.setMediaTarget(createTarget("Title", "Artist"))

        view.setMediaTarget(null)

        assertThat(titleView.isVisible).isFalse()
        assertThat(artistGroup.isVisible).isFalse()
    }

    @Test
    fun media_isAlignedWithDateRow() {
        // The lockscreen adds this padding to the date row that's above the media.
        val padding = 30
        overrideResource(R.dimen.smartspace_padding_horizontal, padding)
        view.onAttachedToWindow()
        view.setMediaTarget(createTarget("Title", "Artist"))

        view.measure(UNSPECIFIED_MEASURE_SPEC, UNSPECIFIED_MEASURE_SPEC)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

        assertThat(titleView.left).isEqualTo(padding)
        assertThat(artistGroup.left).isEqualTo(padding)
        assertThat(view.paddingEnd).isEqualTo(padding)
    }

    @Test
    fun attachedToWindow_updatesDimensions() {
        // The configuration can change while the view is detached, which isn't reported to it.
        val iconSize = iconView.layoutParams.width + 10
        overrideResource(R.dimen.lockscreen_smartspace_subtitle_icon_size, iconSize)

        view.onAttachedToWindow()

        assertThat(iconView.layoutParams.width).isEqualTo(iconSize)
    }

    @Test
    fun attachedToWindow_resetsMinimumSize() {
        // The lockscreen sets the minimum size of the view where it has one for the smartspace
        // cards, which is above the large clock, and doesn't reset it where it doesn't have one.
        view.minimumWidth = 500
        view.minimumHeight = 500

        view.onAttachedToWindow()

        assertThat(view.minimumWidth).isEqualTo(0)
        assertThat(view.minimumHeight).isEqualTo(0)
    }

    @Test
    fun transitionToAod_showsMediaPartway() {
        view.setDozeAmount(0f)
        view.setMediaTarget(createTarget("Title", "Artist"))

        view.setDozeAmount(0.2f)
        assertThat(titleView.isVisible).isFalse()

        view.setDozeAmount(0.5f)
        assertThat(titleView.isVisible).isTrue()
    }

    @Test
    fun transitionFromAod_hidesMediaPartway() {
        view.setMediaTarget(createTarget("Title", "Artist"))

        view.setDozeAmount(0.8f)
        assertThat(titleView.isVisible).isTrue()

        view.setDozeAmount(0.5f)
        assertThat(titleView.isVisible).isFalse()
    }

    @Test
    fun notDozing_hidesMedia() {
        view.setMediaTarget(createTarget("Title", "Artist"))

        view.setDozeAmount(0f)

        assertThat(titleView.isVisible).isFalse()
        assertThat(artistGroup.isVisible).isFalse()
    }

    private fun createTarget(title: String, artist: String?, icon: Icon? = null): SmartspaceTarget =
        SmartspaceTarget.Builder("media", ComponentName("pkg", "cls"), context.user)
            .setFeatureType(SmartspaceTarget.FEATURE_MEDIA)
            .setHeaderAction(
                SmartspaceAction.Builder("title", title).setSubtitle(artist).setIcon(icon).build()
            )
            .build()
}
