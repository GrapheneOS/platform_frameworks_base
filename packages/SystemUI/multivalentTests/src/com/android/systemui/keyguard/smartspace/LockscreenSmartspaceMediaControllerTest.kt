package com.android.systemui.keyguard.smartspace

import android.app.smartspace.SmartspaceTarget
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.PlaybackState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.media.NotificationMediaManager
import com.android.systemui.res.R
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.lockscreen.LockscreenSmartspaceController
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class LockscreenSmartspaceMediaControllerTest : SysuiTestCase() {
    private val mediaManager = mock<NotificationMediaManager>()
    private val smartspaceController = mock<LockscreenSmartspaceController>()
    private val userTracker = mock<UserTracker>()

    private lateinit var underTest: LockscreenSmartspaceMediaController

    @Before
    fun setUp() {
        whenever(userTracker.userHandle).thenReturn(context.user)
        underTest =
            LockscreenSmartspaceMediaController(
                context,
                mediaManager,
                smartspaceController,
                userTracker,
            )
        underTest.start()
    }

    @Test
    fun start_addsMediaListener() {
        verify(mediaManager).addCallback(underTest)
    }

    @Test
    fun playingMedia_setsMediaTarget() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", artist = "Artist"),
            PlaybackState.STATE_PLAYING,
        )

        val target = getMediaTarget()
        assertThat(target.headerAction?.title.toString()).isEqualTo("Title")
        assertThat(target.headerAction?.subtitle.toString()).isEqualTo("Artist")
    }

    @Test
    fun playingMedia_prefersDisplayTitle() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", displayTitle = "Display title"),
            PlaybackState.STATE_PLAYING,
        )

        assertThat(getMediaTarget().headerAction?.title.toString()).isEqualTo("Display title")
    }

    @Test
    fun playingMediaWithoutTitle_usesPlaceholderTitle() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(artist = "Artist"),
            PlaybackState.STATE_PLAYING,
        )

        assertThat(getMediaTarget().headerAction?.title.toString())
            .isEqualTo(context.getString(R.string.music_controls_no_title))
    }

    @Test
    fun pausedMedia_clearsMediaTarget() {
        val metadata = createMetadata(title = "Title", artist = "Artist")
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PAUSED)

        verify(smartspaceController).setMediaTarget(null)
    }

    @Test
    fun bufferingMedia_keepsMediaTarget() {
        // Media is buffering for a moment when its track changes or when it seeks.
        val metadata = createMetadata(title = "Title", artist = "Artist")
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)
        clearInvocations(smartspaceController)

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_BUFFERING)
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)

        verify(smartspaceController, never()).setMediaTarget(anyOrNull())
    }

    @Test
    fun bufferingMedia_withOtherMetadata_updatesMediaTarget() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", artist = "Artist"),
            PlaybackState.STATE_PLAYING,
        )
        clearInvocations(smartspaceController)

        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Next title", artist = "Artist"),
            PlaybackState.STATE_BUFFERING,
        )

        assertThat(getMediaTarget().headerAction?.title.toString()).isEqualTo("Next title")
    }

    @Test
    fun bufferingMedia_thatWasNotPlaying_doesNotSetMediaTarget() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", artist = "Artist"),
            PlaybackState.STATE_BUFFERING,
        )

        verify(smartspaceController, never()).setMediaTarget(anyOrNull())
    }

    @Test
    fun pausedMedia_afterBuffering_clearsMediaTarget() {
        val metadata = createMetadata(title = "Title", artist = "Artist")
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_BUFFERING)

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PAUSED)

        verify(smartspaceController).setMediaTarget(null)
    }

    @Test
    fun unchangedMedia_doesNotUpdateMediaTarget() {
        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", artist = "Artist"),
            PlaybackState.STATE_PLAYING,
        )
        clearInvocations(smartspaceController)

        underTest.onPrimaryMetadataOrStateChanged(
            createMetadata(title = "Title", artist = "Artist"),
            PlaybackState.STATE_PLAYING,
        )

        verify(smartspaceController, never()).setMediaTarget(anyOrNull())
    }

    @Test
    fun mediaIconFoundAfterMetadata_updatesMediaTarget() {
        val metadata = createMetadata(title = "Title", artist = "Artist")
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)
        clearInvocations(smartspaceController)
        val icon = Icon.createWithResource(context, R.drawable.ic_access_alarms_big)
        whenever(mediaManager.mediaIcon).thenReturn(icon)

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)

        assertThat(getMediaTarget().headerAction?.icon).isSameInstanceAs(icon)
    }

    @Test
    fun mediaNotificationUpdatedWithSameIcon_doesNotUpdateMediaTarget() {
        // Each update of the media notification provides a new instance of its icon.
        val metadata = createMetadata(title = "Title", artist = "Artist")
        whenever(mediaManager.mediaIcon)
            .thenReturn(Icon.createWithResource(context, R.drawable.ic_access_alarms_big))
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)
        clearInvocations(smartspaceController)
        whenever(mediaManager.mediaIcon)
            .thenReturn(Icon.createWithResource(context, R.drawable.ic_access_alarms_big))

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)

        verify(smartspaceController, never()).setMediaTarget(anyOrNull())
    }

    @Test
    fun mediaNotificationUpdatedWithOtherIcon_updatesMediaTarget() {
        val metadata = createMetadata(title = "Title", artist = "Artist")
        whenever(mediaManager.mediaIcon)
            .thenReturn(Icon.createWithResource(context, R.drawable.ic_access_alarms_big))
        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)
        clearInvocations(smartspaceController)
        val icon = Icon.createWithResource(context, R.drawable.ic_music_note)
        whenever(mediaManager.mediaIcon).thenReturn(icon)

        underTest.onPrimaryMetadataOrStateChanged(metadata, PlaybackState.STATE_PLAYING)

        assertThat(getMediaTarget().headerAction?.icon).isSameInstanceAs(icon)
    }

    private fun getMediaTarget(): SmartspaceTarget =
        argumentCaptor<SmartspaceTarget>().run {
            verify(smartspaceController).setMediaTarget(capture())
            firstValue
        }

    private fun createMetadata(
        title: String? = null,
        displayTitle: String? = null,
        artist: String? = null,
    ): MediaMetadata =
        MediaMetadata.Builder()
            .apply {
                title?.let { putString(MediaMetadata.METADATA_KEY_TITLE, it) }
                displayTitle?.let { putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, it) }
                artist?.let { putString(MediaMetadata.METADATA_KEY_ARTIST, it) }
            }
            .build()
}
