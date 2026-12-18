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

package com.android.systemui.dynamicisland.data.source

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.res.R
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Media that is playing right now, with previous, pause and next. */
@SysUISingleton
class MediaIslandSource
@Inject
constructor(
    private val context: Context,
    private val outputDialogManager: MediaOutputDialogManager,
) : IslandSource {

    override val content: Flow<List<IslandContent>> = callbackFlow {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        // Only touched on the main thread: the listener and the callbacks all use [handler].
        val controllers = mutableMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
        // Sessions that were recently playing; kept alive across brief pauses/buffering during seeks.
        val recentlyActive = mutableSetOf<MediaSession.Token>()
        val pauseTimers = mutableMapOf<MediaSession.Token, Runnable>()

        fun cancelPauseTimer(token: MediaSession.Token) {
            pauseTimers.remove(token)?.let { handler.removeCallbacks(it) }
        }

        fun publish() {
            trySend(
                controllers.entries.mapNotNull { (token, pair) ->
                    build(pair.first, token in recentlyActive)
                }
            )
        }

        fun updateSessionState(token: MediaSession.Token, state: PlaybackState?) {
            val s = state?.state ?: PlaybackState.STATE_NONE
            when {
                isActivePlaybackState(s) -> {
                    cancelPauseTimer(token)
                    recentlyActive += token
                }
                s == PlaybackState.STATE_PAUSED && token in recentlyActive -> {
                    // Brief pause (e.g. scrubbing seekbar in the media app): keep the island
                    // visible during the grace window so it never disappears and re-pops.
                    cancelPauseTimer(token)
                    val expire = Runnable {
                        pauseTimers.remove(token)
                        recentlyActive -= token
                        publish()
                    }
                    pauseTimers[token] = expire
                    handler.postDelayed(expire, PAUSE_GRACE_MS)
                }
                else -> {
                    cancelPauseTimer(token)
                    recentlyActive -= token
                }
            }
            publish()
        }

        fun sync(active: List<MediaController>?) {
            val byToken = active.orEmpty().associateBy { it.sessionToken }
            controllers.keys.filter { it !in byToken }.forEach { token ->
                val (controller, callback) = controllers.remove(token)!!
                controller.unregisterCallback(callback)
                cancelPauseTimer(token)
                recentlyActive -= token
            }
            byToken.forEach { (token, controller) ->
                if (token !in controllers) {
                    val callback =
                        object : MediaController.Callback() {
                            override fun onPlaybackStateChanged(state: PlaybackState?) =
                                updateSessionState(token, state)

                            override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                        }
                    controller.registerCallback(callback, handler)
                    controllers[token] = controller to callback
                    if (isActivePlaybackState(controller.playbackState?.state)) {
                        recentlyActive += token
                    }
                }
            }
            publish()
        }

        val listener = MediaSessionManager.OnActiveSessionsChangedListener { sync(it) }
        manager.addOnActiveSessionsChangedListener(listener, null, handler)
        handler.post { sync(manager.getActiveSessions(null)) }

        awaitClose {
            manager.removeOnActiveSessionsChangedListener(listener)
            handler.post {
                pauseTimers.values.forEach { handler.removeCallbacks(it) }
                pauseTimers.clear()
                recentlyActive.clear()
                controllers.values.forEach { (controller, callback) ->
                    controller.unregisterCallback(callback)
                }
                controllers.clear()
            }
        }
    }

    private fun isActivePlaybackState(state: Int?): Boolean =
        when (state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
            else -> false
        }

    private fun build(controller: MediaController, keepWhilePaused: Boolean): IslandContent? {
        val state = controller.playbackState ?: return null
        val active = isActivePlaybackState(state.state)
        val pausedGrace = state.state == PlaybackState.STATE_PAUSED && keepWhilePaused
        if (!active && !pausedGrace) return null
        val isPlaying = state.state == PlaybackState.STATE_PLAYING
        val metadata = controller.metadata
        val pkg = controller.packageName
        val title =
            metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                ?: context.appLabel(pkg).toString()
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val progress =
            if (duration > 0) (state.position.toFloat() / duration).coerceIn(0f, 1f) else null
        val artwork =
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val controls = controller.transportControls
        val actions = mutableListOf<IslandAction>()
        if (state.actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) {
            actions +=
                IslandAction(
                    context.getString(R.string.dynamic_island_media_previous),
                    context.getDrawable(R.drawable.ic_island_prev),
                    collapseOnClick = false,
                ) { controls.skipToPrevious() }
        }
        actions +=
            if (pausedGrace) {
                IslandAction(
                    context.getString(R.string.dynamic_island_media_play),
                    context.getDrawable(R.drawable.ic_island_play),
                    collapseOnClick = false,
                ) { controls.play() }
            } else {
                IslandAction(
                    context.getString(R.string.dynamic_island_media_pause),
                    context.getDrawable(R.drawable.ic_island_pause),
                    collapseOnClick = false,
                ) { controls.pause() }
            }
        if (state.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) {
            actions +=
                IslandAction(
                    context.getString(R.string.dynamic_island_media_next),
                    context.getDrawable(R.drawable.ic_island_next),
                    collapseOnClick = false,
                ) { controls.skipToNext() }
        }
        // Like the player of Quick Settings: where the output of the sound goes
        actions +=
            IslandAction(
                context.getString(R.string.dynamic_island_media_output),
                context.getDrawable(R.drawable.ic_island_output),
                collapseOnClick = true,
            ) {
                outputDialogManager.createAndShowWithController(
                    context.user,
                    pkg,
                    null,
                    token = controller.sessionToken,
                )
            }
        val canSeek = duration > 0L && (state.actions and PlaybackState.ACTION_SEEK_TO != 0L)
        return IslandContent(
            key = "media-$pkg",
            source = IslandSourceType.MEDIA,
            priority = IslandPriority.MEDIA,
            title = title,
            subtitle = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            // The cover, as in the player of Quick Settings, with the app as its badge
            icon = artwork?.let { BitmapDrawable(context.resources, it) } ?: context.appIcon(pkg),
            badge = if (artwork != null) context.appIcon(pkg) else null,
            iconIsMonochrome = false,
            progress = progress,
            durationMs = duration,
            positionMs = state.position.coerceAtLeast(0L),
            playbackPositionUpdatedAt = if (isPlaying) state.lastPositionUpdateTime else 0L,
            onSeekTo = if (canSeek) { posMs -> controls.seekTo(posMs) } else null,
            actions = actions,
            animation = if (pausedGrace) IslandAnimation.None else IslandAnimation.Music,
            longRunning = true,
            onTap = controller.sessionActivity?.let { intent -> { intent.sendSafely() } },
        )
    }

    private companion object {
        // Keep the media island alive across pauses.
        // The player stays after a pause, like the one of Quick Settings did
        const val PAUSE_GRACE_MS = 10 * 60_000L
    }
}
