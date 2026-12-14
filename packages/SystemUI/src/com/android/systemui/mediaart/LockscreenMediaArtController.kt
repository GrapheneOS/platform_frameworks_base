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

package com.android.systemui.mediaart

import android.content.Context
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.statusbar.NotificationShadeWindowController
import com.android.systemui.statusbar.policy.KeyguardStateController
import javax.inject.Inject

/**
 * "Media cover art" (Graphium > Extra features): while music plays, the lock screen shows the
 * album art behind the clock and notifications instead of the wallpaper, with an optional
 * filter (grayscale, blur), opacity and blur strength. Not shown on the always-on display.
 */
@SysUISingleton
class LockscreenMediaArtController
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val shadeWindowController: NotificationShadeWindowController,
    private val keyguardStateController: KeyguardStateController,
    private val statusBarStateController: StatusBarStateController,
) : CoreStartable {

    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private var controller: MediaController? = null
    private var art: Bitmap? = null
    private var playing = false
    private var artView: ImageView? = null

    private val controllerCallback =
        object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                art = artOf(metadata)
                update()
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                playing = state?.state == PlaybackState.STATE_PLAYING
                update()
            }

            override fun onSessionDestroyed() {
                follow(null)
            }
        }

    override fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
        for (name in
            listOf(
                Settings.Secure.LOCKSCREEN_MEDIA_ART,
                Settings.Secure.LOCKSCREEN_MEDIA_ART_FILTER,
                Settings.Secure.LOCKSCREEN_MEDIA_ART_ALPHA,
                Settings.Secure.LOCKSCREEN_MEDIA_ART_BLUR,
            )) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(name),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        keyguardStateController.addCallback(
            object : KeyguardStateController.Callback {
                override fun onKeyguardShowingChanged() = update()
            }
        )
        statusBarStateController.addCallback(
            object : StatusBarStateController.StateListener {
                override fun onDozingChanged(isDozing: Boolean) = update()

                override fun onStateChanged(newState: Int) = update()
            }
        )
        runCatching {
            sessionManager?.addOnActiveSessionsChangedListener(
                { sessions -> pickSession(sessions) },
                null,
                handler,
            )
            pickSession(sessionManager?.getActiveSessions(null))
        }
    }

    /** Follows the session that plays, or else the first one. */
    private fun pickSession(sessions: List<MediaController>?) {
        val list = sessions.orEmpty()
        follow(list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull())
    }

    private fun follow(next: MediaController?) {
        if (next?.sessionToken == controller?.sessionToken && next != null) return
        controller?.unregisterCallback(controllerCallback)
        controller = next
        next?.registerCallback(controllerCallback, handler)
        art = artOf(next?.metadata)
        playing = next?.playbackState?.state == PlaybackState.STATE_PLAYING
        update()
    }

    private fun artOf(metadata: MediaMetadata?): Bitmap? =
        metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)

    private fun update() {
        val show =
            ExtSettings.LOCKSCREEN_MEDIA_ART.get(context) &&
                art != null &&
                playing &&
                keyguardStateController.isShowing &&
                !statusBarStateController.isDozing
        val view = if (show) ensureView() else artView
        if (view == null) return
        if (!show) {
            view.visibility = View.GONE
            view.setImageDrawable(null)
            return
        }
        view.setImageBitmap(art)
        view.alpha = ExtSettings.LOCKSCREEN_MEDIA_ART_ALPHA.get(context).coerceIn(10, 100) / 100f
        val filter = ExtSettings.LOCKSCREEN_MEDIA_ART_FILTER.get(context)
        val grayscale = filter == 1 || filter == 3
        val blur = filter == 2 || filter == 3
        view.colorFilter =
            if (grayscale) ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            else null
        val radius =
            ExtSettings.LOCKSCREEN_MEDIA_ART_BLUR.get(context).coerceIn(1, 100) *
                context.resources.displayMetrics.density
        view.setRenderEffect(
            if (blur) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            else null
        )
        view.visibility = View.VISIBLE
    }

    /** The art view, at the bottom of the shade window so everything else stays above it. */
    private fun ensureView(): ImageView? {
        artView?.let {
            return it
        }
        val root: ViewGroup = shadeWindowController.windowRootView ?: return null
        val view =
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility = View.GONE
            }
        root.addView(
            view,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        artView = view
        return view
    }
}
