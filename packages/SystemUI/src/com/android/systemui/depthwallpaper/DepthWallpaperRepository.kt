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

package com.android.systemui.depthwallpaper

import android.app.ActivityManager
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.res.R
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The shape of the subject of the depth wallpaper, which the lock screen cuts out of the large
 * clock so that the clock appears behind it. Null when there is nothing to cut: no depth wallpaper
 * chosen, another lock wallpaper set since, or the always-on display, which shows no wallpaper.
 */
@SysUISingleton
class DepthWallpaperRepository
@Inject
constructor(
    @Application private val context: Context,
    @Main private val handler: Handler,
    private val statusBarStateController: StatusBarStateController,
) {
    private val state = MutableStateFlow<ImageBitmap?>(null)
    val mask: StateFlow<ImageBitmap?> = state

    private var loadedScene = 0
    private var loaded: ImageBitmap? = null

    init {
        handler.post { start() }
    }

    private fun start() {
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = update()
            }
        for (name in
            listOf(
                Settings.Secure.LOCKSCREEN_DEPTH_SCENE,
                Settings.Secure.LOCKSCREEN_DEPTH_WALLPAPER_ID,
            )) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(name),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        val filter =
            IntentFilter(Intent.ACTION_WALLPAPER_CHANGED).apply {
                addAction(Intent.ACTION_USER_SWITCHED)
            }
        context.registerReceiverAsUser(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = update()
            },
            UserHandle.ALL,
            filter,
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
        statusBarStateController.addCallback(
            object : StatusBarStateController.StateListener {
                override fun onDozingChanged(isDozing: Boolean) = update()
            }
        )
        update()
    }

    private fun update() {
        state.value = if (statusBarStateController.isDozing) null else currentMask()
    }

    private fun currentMask(): ImageBitmap? {
        val user = ActivityManager.getCurrentUser()
        val scene = ExtSettings.LOCKSCREEN_DEPTH_SCENE.get(context, user)
        val resource =
            when (scene) {
                1 -> R.drawable.depth_mask_peaks
                2 -> R.drawable.depth_mask_planet
                3 -> R.drawable.depth_mask_monolith
                else -> return null
            }
        val wallpaperId =
            context
                .getSystemService(WallpaperManager::class.java)
                ?.getWallpaperIdForUser(WallpaperManager.FLAG_LOCK, user)
        if (wallpaperId != ExtSettings.LOCKSCREEN_DEPTH_WALLPAPER_ID.get(context, user)) {
            return null
        }
        if (scene != loadedScene) {
            loaded = BitmapFactory.decodeResource(context.resources, resource)?.asImageBitmap()
            loadedScene = scene
        }
        return loaded
    }
}
