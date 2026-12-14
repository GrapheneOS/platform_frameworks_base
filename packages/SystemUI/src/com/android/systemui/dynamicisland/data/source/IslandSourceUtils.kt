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
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/** The launcher icon of [packageName], or null if it is not installed. */
internal fun Context.appIcon(packageName: String): Drawable? =
    try {
        packageManager.getApplicationIcon(packageName)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

/** The label of [packageName], or the package name if it is not installed. */
internal fun Context.appLabel(packageName: String): CharSequence =
    try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0))
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }
