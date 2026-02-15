package com.android.systemui.keyguard.smartspace

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.text.TextUtils
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.media.NotificationMediaManager
import com.android.systemui.media.remedia.data.model.MediaDataUtils
import com.android.systemui.res.R
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.lockscreen.LockscreenSmartspaceController
import javax.inject.Inject

/**
 * Sets the playing media as the media target of the lockscreen smartspace, which shows it while
 * dozing.
 */
@SysUISingleton
class LockscreenSmartspaceMediaController
@Inject
constructor(
    private val context: Context,
    private val mediaManager: NotificationMediaManager,
    private val smartspaceController: LockscreenSmartspaceController,
    private val userTracker: UserTracker,
) : CoreStartable, NotificationMediaManager.MediaListener {
    private var title: CharSequence? = null
    private var artist: CharSequence? = null
    private var icon: Icon? = null

    override fun start() {
        mediaManager.addCallback(this)
    }

    override fun onPrimaryMetadataOrStateChanged(metadata: MediaMetadata?, state: Int) {
        // Media is buffering for a moment when its track changes or when it seeks. It stays shown
        // then, rather than being hidden until it's playing again.
        val isPlaying =
            MediaDataUtils.isPlayingState(state) ||
                (this.title != null && MediaDataUtils.isConnectingState(state))
        val title = if (metadata != null && isPlaying) getTitle(metadata) else null
        val artist =
            if (title != null) metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST) else null
        // The media notification, which provides the icon, can be found after the metadata.
        val icon = if (title != null) mediaManager.mediaIcon else null
        if (
            TextUtils.equals(title, this.title) &&
                TextUtils.equals(artist, this.artist) &&
                isSameIcon(icon, this.icon)
        ) {
            return
        }
        this.title = title
        this.artist = artist
        this.icon = icon
        smartspaceController.setMediaTarget(title?.let { createTarget(it, artist, icon) })
    }

    /** Each update of the media notification provides a new instance of its icon. */
    private fun isSameIcon(icon: Icon?, other: Icon?): Boolean =
        if (icon != null && other != null) icon.sameAs(other) else icon === other

    private fun getTitle(metadata: MediaMetadata): CharSequence =
        metadata.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).takeUnless { it.isNullOrEmpty() }
            ?: metadata.getText(MediaMetadata.METADATA_KEY_TITLE).takeUnless { it.isNullOrEmpty() }
            ?: context.getString(R.string.music_controls_no_title)

    private fun createTarget(
        title: CharSequence,
        artist: CharSequence?,
        icon: Icon?,
    ): SmartspaceTarget =
        SmartspaceTarget.Builder(
                MEDIA_TARGET_ID,
                ComponentName(context, LockscreenSmartspaceMediaController::class.java),
                userTracker.userHandle,
            )
            .setFeatureType(SmartspaceTarget.FEATURE_MEDIA)
            .setHeaderAction(
                SmartspaceAction.Builder(MEDIA_ACTION_ID, title.toString())
                    .setSubtitle(artist)
                    .setIcon(icon)
                    .build()
            )
            .build()

    private companion object {
        const val MEDIA_TARGET_ID = "lockscreen_media"
        const val MEDIA_ACTION_ID = "lockscreen_media_title"
    }
}
