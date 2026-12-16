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

package com.android.systemui.qs.panels.ui.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.lifecycle.HydratedActivatable
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The stream the volume slider controls, and its volume. */
data class VolumeSliderState(
    val stream: Int = AudioManager.STREAM_MUSIC,
    val volume: Int = 0,
    val minVolume: Int = 0,
    val maxVolume: Int = 1,
)

/**
 * View model of the volume slider tile. It controls media, or the stream in use: the call during a
 * call, the ringer while ringing and the alarm while one is sounding.
 */
class VolumeSliderViewModel
@AssistedInject
constructor(
    @Application private val context: Context,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
) : HydratedActivatable() {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!

    private val stateFlow: Flow<VolumeSliderState> =
        callbackFlow {
                val handler = Handler(Looper.getMainLooper())
                val playbackCallback =
                    object : AudioManager.AudioPlaybackCallback() {
                        override fun onPlaybackConfigChanged(
                            configs: MutableList<AudioPlaybackConfiguration>?
                        ) {
                            trySend(Unit)
                        }
                    }
                val modeListener = AudioManager.OnModeChangedListener { trySend(Unit) }
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) {
                            trySend(Unit)
                        }
                    }
                audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
                audioManager.addOnModeChangedListener(context.mainExecutor, modeListener)
                context.registerReceiver(
                    receiver,
                    IntentFilter().apply {
                        addAction(AudioManager.VOLUME_CHANGED_ACTION)
                        addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION)
                    },
                    Context.RECEIVER_NOT_EXPORTED,
                )
                trySend(Unit)
                awaitClose {
                    audioManager.unregisterAudioPlaybackCallback(playbackCallback)
                    audioManager.removeOnModeChangedListener(modeListener)
                    context.unregisterReceiver(receiver)
                }
            }
            .conflate()
            .map { readState() }
            .distinctUntilChanged()
            .flowOn(backgroundDispatcher)

    val state: VolumeSliderState by stateFlow.hydratedStateOf(VolumeSliderState())

    suspend fun setVolume(stream: Int, volume: Int) {
        withContext(backgroundDispatcher) {
            // Changing the ringer can be refused while Do Not Disturb is on
            runCatching { audioManager.setStreamVolume(stream, volume, 0) }
        }
    }

    private fun activeStream(): Int =
        when (audioManager.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
            AudioManager.MODE_RINGTONE -> AudioManager.STREAM_RING
            else -> {
                val isAlarm =
                    audioManager.activePlaybackConfigurations.any {
                        it.audioAttributes.usage == AudioAttributes.USAGE_ALARM
                    }
                if (isAlarm) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
            }
        }

    private fun readState(): VolumeSliderState {
        val stream = activeStream()
        return VolumeSliderState(
            stream = stream,
            volume = audioManager.getStreamVolume(stream),
            minVolume = audioManager.getStreamMinVolume(stream),
            maxVolume = audioManager.getStreamMaxVolume(stream),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(): VolumeSliderViewModel
    }
}
