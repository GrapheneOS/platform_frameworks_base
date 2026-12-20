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

package com.android.systemui.cocoon

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.channels.BufferOverflow
import android.os.PowerManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The Cocoon options, and how far its cards are open. Shared with the parts of the lock screen
 * that make room for it. */
@SysUISingleton
class CocoonLockscreenState
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
) {
    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled

    private val mutableOptions = MutableStateFlow(Options())
    val options: StateFlow<Options> = mutableOptions

    /** Something happened in Cocoon; the value leans to the side it went, from -1 to 1. */
    val disturbances =
        MutableSharedFlow<Float>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    /** Sends a wave through Cocoon and what is around it, when the water animation is on. */
    fun disturb(lean: Float = 0f) {
        if (options.value.animation != ANIMATION_DROP) return
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return
        disturbances.tryEmit(lean)
    }

    /** Counts the times the screen went off. */
    val screenOffs = MutableStateFlow(0)

    /**
     * What the lock screen shows is kept here, so it is still the same after the PIN or password
     * screen has come and gone. Only the screen going off, or leaving the lock screen, resets it.
     */
    var savedCardId: String? = null
    var savedOpen: Float = 0f
    var savedCurrentId: String? = null
    var savedLastIndex: Int = 0

    /** The count of screen-offs that were already answered with a reset. */
    var handledScreenOffs: Int = 0

    /** What was open when the PIN screen came, to bring back if it goes away again. */
    var restoreCardId: String? = null
    var restoreOpen: Float = 0f

    fun forgetView() {
        restoreCardId = null
        restoreOpen = 0f
        savedCardId = null
        savedOpen = 0f
        savedCurrentId = null
        savedLastIndex = 0
    }

    /** Whether the pill is on the lock screen. */
    val showing = MutableStateFlow(false)

    /** 0 while the cards are closed, 1 when they are fully open. */
    val openProgress = MutableStateFlow(0f)

    /** Whether cards are showing, over which the fingerprint sensor must not react. */
    val cardsOpen = MutableStateFlow(false)

    init {
        handler.post { start() }
    }

    private fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = refresh()
            }
        for (key in KEYS) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(key),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        context.registerReceiverAsUser(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = refresh()
            },
            UserHandle.ALL,
            IntentFilter(Intent.ACTION_USER_SWITCHED),
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
        context.registerReceiverAsUser(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    screenOffs.value++
                }
            },
            UserHandle.ALL,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
        refresh()
    }

    private fun refresh() {
        val user = android.app.ActivityManager.getCurrentUser()
        val resolver = context.contentResolver
        fun read(key: String, fallback: Int) =
            Settings.Secure.getIntForUser(resolver, key, fallback, user)
        // Cocoon is on by default. The value is written out so that the parts of the system that
        // only look for a 1 agree with it.
        if (Settings.Secure.getStringForUser(resolver, KEY_ENABLED, user) == null) {
            Settings.Secure.putIntForUser(resolver, KEY_ENABLED, 1, user)
        }
        mutableEnabled.value = read(KEY_ENABLED, 1) == 1
        mutableOptions.value =
            Options(
                content = read(KEY_CONTENT, CONTENT_FOLLOW_PHONE),
                animation = read(KEY_ANIMATION, ANIMATION_DROP),
                curves = read(KEY_CURVES, 1) == 1,
                haptics = read(KEY_HAPTICS, 1) == 1,
                fingerprintIcon = read(KEY_FINGERPRINT_ICON, ICON_ALWAYS_HIDE),
            )
    }

    data class Options(
        val content: Int = CONTENT_FOLLOW_PHONE,
        val animation: Int = ANIMATION_DROP,
        val curves: Boolean = true,
        val haptics: Boolean = true,
        val fingerprintIcon: Int = ICON_ALWAYS_HIDE,
    )

    companion object {
        const val KEY_ENABLED = "cocoon_lockscreen_enabled"
        const val KEY_CONTENT = "cocoon_content"
        const val KEY_ANIMATION = "cocoon_animation"
        const val KEY_CURVES = "cocoon_curves"
        const val KEY_HAPTICS = "cocoon_haptics"
        const val KEY_FINGERPRINT_ICON = "cocoon_fingerprint_icon"

        const val CONTENT_FOLLOW_PHONE = 0
        const val CONTENT_ALL = 1
        const val CONTENT_NAMES = 2
        const val ANIMATION_DROP = 0
        const val ANIMATION_SIMPLE = 1
        const val ANIMATION_NONE = 2
        const val ICON_HIDE_WHILE_SHOWING = 0
        const val ICON_ALWAYS_HIDE = 1
        const val ICON_NEVER_HIDE = 2

        private val KEYS =
            listOf(
                KEY_ENABLED,
                KEY_CONTENT,
                KEY_ANIMATION,
                KEY_CURVES,
                KEY_HAPTICS,
                KEY_FINGERPRINT_ICON,
            )
    }
}
