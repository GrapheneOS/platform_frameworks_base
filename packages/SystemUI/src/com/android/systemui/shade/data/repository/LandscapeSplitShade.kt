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

package com.android.systemui.shade.data.repository

import android.app.ActivityThread
import android.content.res.Configuration
import android.content.res.Resources
import android.ext.settings.ExtSettings

/**
 * "Split shade in landscape" (Graphium > Extra features): on a phone turned sideways, quick
 * settings and the notifications sit side by side, each half as wide. Takes effect at the next
 * rotation.
 */
object LandscapeSplitShade {
    @JvmStatic
    fun enabled(resources: Resources): Boolean {
        if (resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            return false
        }
        val context = ActivityThread.currentApplication() ?: return false
        return ExtSettings.LANDSCAPE_SPLIT_SHADE.get(context)
    }
}
