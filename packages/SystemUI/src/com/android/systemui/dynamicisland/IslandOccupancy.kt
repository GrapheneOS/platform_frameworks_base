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

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.android.systemui.res.R
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Where the Dynamic Island is on the screen right now. The status bar listens to this and hides
 * the items the island covers, completely or only partly, so no half of an icon sticks out
 * from behind it. Everything runs on the main thread.
 */
object IslandOccupancy {
    /** The island's rectangle on the screen, or null while it is not showing. */
    @JvmStatic
    var bounds: Rect? = null
        private set

    private val listeners = CopyOnWriteArraySet<Runnable>()

    @JvmStatic
    fun set(newBounds: Rect?) {
        if (bounds == newBounds) return
        bounds = newBounds?.let { Rect(it) }
        listeners.forEach { it.run() }
    }

    @JvmStatic fun addListener(listener: Runnable) = listeners.add(listener)

    @JvmStatic fun removeListener(listener: Runnable) = listeners.remove(listener)

    /**
     * Hides every item under [root] that overlaps [island] and shows again the ones this hid before
     * and that are free now. Only the alpha is changed, so nothing is laid out again.
     */
    @JvmStatic
    fun applyTo(root: ViewGroup, island: Rect?) {
        val location = IntArray(2)
        // An icon is drawn a little outside its bounds, so an item that is only close to the island
        // goes as well, instead of showing half of it from behind the island.
        val margin = (MARGIN_DP * root.resources.displayMetrics.density).toInt()
        val covered = island?.let { Rect(it).apply { inset(-margin, -margin) } }
        visit(root, covered, location)
    }

    private const val MARGIN_DP = 6

    private fun visit(group: ViewGroup, island: Rect?, location: IntArray) {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ViewGroup && !isItem(child)) {
                visit(child, island, location)
            } else {
                update(child, island, location)
            }
        }
    }

    /** Icons, the clock and the battery are items even though they are view groups. */
    private fun isItem(view: ViewGroup): Boolean {
        val name = view.javaClass.simpleName
        return name == "StatusBarIconView" ||
            name == "ModernStatusBarView" ||
            name == "BatteryMeterView" ||
            name == "Clock" ||
            name == "ComposeView"
    }

    private fun update(view: View, island: Rect?, location: IntArray) {
        val hiddenAlpha = view.getTag(R.id.island_hidden_alpha) as? Float
        val covered =
            island != null &&
                view.visibility == View.VISIBLE &&
                view.width > 0 &&
                view.height > 0 &&
                run {
                    view.getLocationOnScreen(location)
                    Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
                        .let { Rect.intersects(it, island) }
                }
        if (covered && hiddenAlpha == null) {
            view.setTag(R.id.island_hidden_alpha, view.alpha)
            view.alpha = 0f
        } else if (!covered && hiddenAlpha != null) {
            view.alpha = hiddenAlpha
            view.setTag(R.id.island_hidden_alpha, null)
        }
    }
}
