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

/**
 * The Quick Settings folder: a 2x2 block of places.
 *
 * The first four tiles take one place each. Later tiles split a place in four, starting with the
 * 4th place: tiles 5 to 7 join tile 4, tiles 8 to 10 join tile 3, tiles 11 to 13 join tile 2 and
 * tiles 14 to 16 join tile 1.
 *
 * Tiles in the folder stay in the list of current tiles, so they are created, updated and removed
 * like any other tile. This model only says which of them are drawn inside the folder. [tiles] has
 * no gaps and is in the order above, so the places reflow when a tile is removed.
 */
data class QsFolderModel(
    val enabled: Boolean = false,
    val tiles: List<TileSpec> = emptyList(),
    /** The grid cell of the top start corner of the folder, on the first page. */
    val row: Int = 0,
    val column: Int = 0,
) {
    val isFull: Boolean
        get() = tiles.size >= CAPACITY

    /** Adds [spec] to the next free spot. A full folder is returned unchanged. */
    fun add(spec: TileSpec): QsFolderModel =
        if (spec in tiles || isFull) this else copy(tiles = tiles + spec)

    /**
     * Handles [spec] being dropped on the tile at [index]. A tile of the folder moves there. A new
     * tile always takes the next free spot, wherever it was dropped.
     */
    fun insert(spec: TileSpec, index: Int): QsFolderModel {
        if (spec !in tiles) return add(spec)
        val newTiles = tiles.toMutableList()
        newTiles.remove(spec)
        newTiles.add(index.coerceIn(0, newTiles.size), spec)
        return copy(tiles = newTiles)
    }

    fun remove(specs: Collection<TileSpec>): QsFolderModel =
        copy(tiles = tiles.filterNot { it in specs })

    /** Drops tiles that are not in [specs] anymore. */
    fun retain(specs: Collection<TileSpec>): QsFolderModel =
        copy(tiles = tiles.filter { it in specs })

    /**
     * Orders [currentTiles] with the grid tiles first and the folder tiles last, so that grid
     * positions match positions in the list of current tiles.
     */
    fun arrange(currentTiles: List<TileSpec>): List<TileSpec> {
        val current = currentTiles.distinct()
        return current.filterNot { it in tiles } + tiles.filter { it in current }
    }

    companion object {
        /**
         * Orders [currentTiles] with the grid tiles first and the tiles of all [folders] last, folder
         * by folder, so that grid positions match positions in the list of current tiles.
         */
        fun arrangeAll(folders: List<QsFolderModel>, currentTiles: List<TileSpec>): List<TileSpec> {
            val current = currentTiles.distinct()
            val inFolders = folders.flatMap { it.tiles }.toSet()
            return current.filterNot { it in inFolders } +
                folders.flatMap { it.tiles }.filter { it in current }
        }

        const val PLACE_COUNT = 4
        const val TILES_PER_PLACE = 4
        const val CAPACITY = PLACE_COUNT * TILES_PER_PLACE

        /** The index in [tiles] of the tile shown at [position] of [place]. */
        fun indexAt(place: Int, position: Int): Int =
            if (position == 0) {
                place
            } else {
                PLACE_COUNT + (PLACE_COUNT - 1 - place) * (TILES_PER_PLACE - 1) + position - 1
            }

        /** The contents of each place, for a folder holding [tiles]. */
        fun <T> places(tiles: List<T>): List<List<T>> =
            List(PLACE_COUNT) { place ->
                (0 until TILES_PER_PLACE).mapNotNull { tiles.getOrNull(indexAt(place, it)) }
            }
    }
}
