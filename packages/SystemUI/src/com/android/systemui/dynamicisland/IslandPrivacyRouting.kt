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

package com.android.systemui.dynamicisland

/**
 * Whether the Dynamic Island shows the privacy indicators (the island and its privacy switch are
 * on). While it does, the status bar does not also show the privacy chip and dot beside the
 * battery; when the island window is not on the screen, they come back there. Written by the
 * island, read by the status bar events.
 */
object IslandPrivacyRouting {
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<Runnable>()

    /** The island and its privacy switch are on. */
    @Volatile private var enabled = false

    /** The island window is on the screen. */
    @Volatile private var windowShown = false

    /**
     * Whether privacy use goes to the island instead of beside the battery. Only while the island
     * window is really on the screen: otherwise the status bar shows the chip and dot as a
     * fallback.
     */
    @JvmStatic
    val showsPrivacy: Boolean
        get() = enabled && windowShown

    @JvmStatic
    fun setEnabled(value: Boolean) = update { enabled = value }

    @JvmStatic
    fun setWindowShown(value: Boolean) = update { windowShown = value }

    @JvmStatic fun addListener(listener: Runnable) = listeners.add(listener)

    @JvmStatic fun removeListener(listener: Runnable) = listeners.remove(listener)

    private fun update(change: () -> Unit) {
        val before = showsPrivacy
        change()
        if (showsPrivacy != before) listeners.forEach { it.run() }
    }
}
