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

package com.android.systemui.qs.panels.shared.model

import com.android.systemui.qs.pipeline.shared.TileSpec

/** The tiles that are sliders. They are at least two cells long. */
object SliderTiles {
    const val BRIGHTNESS_SPEC = "brightness_slider"
    const val VOLUME_SPEC = "volume_slider"

    val BRIGHTNESS: TileSpec = TileSpec.create(BRIGHTNESS_SPEC)
    val VOLUME: TileSpec = TileSpec.create(VOLUME_SPEC)

    fun isSlider(spec: TileSpec): Boolean = spec == BRIGHTNESS || spec == VOLUME
}

/**
 * What the user chose about the height of tiles. Whether a tile is wide is kept in the set of large
 * tiles. A tile grows in one direction at a time.
 *
 * @param tall tiles that grow in height
 * @param long sliders that are four cells long instead of two
 */
data class TileShapes(
    val tall: Set<TileSpec> = DEFAULT_TALL,
    val long: Set<TileSpec> = emptySet(),
) {
    fun isTall(spec: TileSpec): Boolean = spec in tall

    fun isLong(spec: TileSpec): Boolean = spec in long

    fun with(spec: TileSpec, isTall: Boolean, isLong: Boolean): TileShapes =
        TileShapes(
            tall = if (isTall) tall + spec else tall - spec,
            long = if (isLong) long + spec else long - spec,
        )

    fun sizeOf(spec: TileSpec, isLarge: Boolean, largeSpan: Int): TileSize =
        if (SliderTiles.isSlider(spec)) {
            val length = if (isLong(spec)) 4 else 2
            if (isTall(spec)) TileSize(1, length) else TileSize(length)
        } else if (isTall(spec)) {
            TileSize(1, 2)
        } else {
            TileSize(if (isLarge) largeSpan else 1)
        }

    companion object {
        /** The sliders stand upright beside the folder. */
        val DEFAULT_TALL: Set<TileSpec> = setOf(SliderTiles.BRIGHTNESS, SliderTiles.VOLUME)
    }
}
