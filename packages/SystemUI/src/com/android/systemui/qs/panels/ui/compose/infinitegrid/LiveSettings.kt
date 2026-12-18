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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * A GraphiumOS number setting as Compose state: it starts with [read] and changes as soon as the
 * user changes the setting, so the quick settings panel does not need to be rebuilt.
 */
@Composable
fun rememberLiveSetting(key: String, read: (Context) -> Int): Int {
    val context = LocalContext.current
    var value by remember(key) { mutableIntStateOf(read(context)) }
    DisposableEffect(key) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    value = read(context)
                }
            }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(key),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return value
}

/**
 * "Media player size" of Settings > Graphium > Quick settings, live: [QsMediaPlacement.FULL], the
 * size of four tiles, [QsMediaPlacement.COMPACT], a single row, or [QsMediaPlacement.HIDDEN].
 */
@Composable
fun rememberQsMediaStyle(): Int =
    rememberLiveSetting(Settings.Secure.QS_MEDIA_STYLE) {
        android.ext.settings.ExtSettings.QS_MEDIA_STYLE.get(it)
    }

/** [rememberLiveSetting] for an on/off setting. */
@Composable
fun rememberLiveBool(key: String, read: (Context) -> Boolean): Boolean =
    rememberLiveSetting(key) { if (read(it)) 1 else 0 } != 0
