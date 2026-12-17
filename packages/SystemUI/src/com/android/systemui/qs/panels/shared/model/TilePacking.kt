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

/** The size of a tile, in grid cells. */
data class TileSize(val width: Int, val height: Int = 1)

/** The cells taken by a tile. */
data class TileSlot(val row: Int, val column: Int, val width: Int, val height: Int) {
    fun covers(cellRow: Int, cellColumn: Int): Boolean =
        cellRow in row until row + height && cellColumn in column until column + width
}

/**
 * Places tiles of any size in a grid of [columns], in order: each tile takes the first free cells
 * found after the start of the one before it. Reading the grid row by row therefore gives the tiles
 * in their order, and rows beside tall tiles are filled.
 *
 * @param reserved cells taken by something else
 */
class TilePacker(private val columns: Int, private val reserved: TileSlot? = null) {
    private val placed = mutableListOf<TileSlot>()
    private var row = 0
    private var column = 0

    fun isFree(cellRow: Int, cellColumn: Int): Boolean =
        reserved?.covers(cellRow, cellColumn) != true &&
            placed.none { it.covers(cellRow, cellColumn) }

    fun place(size: TileSize): TileSlot {
        val width = size.width.coerceIn(1, columns)
        val height = size.height.coerceAtLeast(1)
        while (true) {
            if (column + width <= columns && fits(width, height)) {
                return TileSlot(row, column, width, height).also { placed.add(it) }
            }
            column++
            if (column >= columns) {
                column = 0
                row++
            }
        }
    }

    private fun fits(width: Int, height: Int): Boolean =
        (row until row + height).all { r ->
            (column until column + width).all { c -> isFree(r, c) }
        }
}

fun packTiles(sizes: List<TileSize>, columns: Int, reserved: TileSlot? = null): List<TileSlot> {
    val packer = TilePacker(columns, reserved)
    return sizes.map { packer.place(it) }
}

/** The number of rows used by [slots]. */
fun rowCount(slots: List<TileSlot>): Int = slots.maxOfOrNull { it.row + it.height } ?: 0

/** Splits [items] into pages of [rows]. [reserved] is only taken on the first page. */
fun <T> packIntoPages(
    items: List<T>,
    sizeOf: (T) -> TileSize,
    columns: Int,
    rows: Int,
    reserved: TileSlot? = null,
): List<List<T>> {
    val pages = mutableListOf<List<T>>()
    var page = mutableListOf<T>()
    var packer = TilePacker(columns, reserved)
    for (item in items) {
        val slot = packer.place(sizeOf(item))
        val isBelowPage = slot.row + slot.height > rows
        val isPageUsed = page.isNotEmpty() || (pages.isEmpty() && reserved != null)
        if (isBelowPage && isPageUsed) {
            pages.add(page)
            page = mutableListOf()
            packer = TilePacker(columns)
            packer.place(sizeOf(item))
        }
        page.add(item)
    }
    if (page.isNotEmpty() || (pages.isEmpty() && reserved != null)) {
        pages.add(page)
    }
    return pages
}

/** The lowest row the folder can start at, to stay on a first page of four rows. */
const val MAX_FOLDER_ROW = 2

/** The cells of the folder on the first page, kept inside the grid. Its size never changes. */
fun folderSlot(columns: Int, row: Int = 0, column: Int = 0): TileSlot {
    val width = minOf(2, columns)
    return TileSlot(
        row.coerceIn(0, MAX_FOLDER_ROW),
        column.coerceIn(0, columns - width),
        width,
        2,
    )
}
