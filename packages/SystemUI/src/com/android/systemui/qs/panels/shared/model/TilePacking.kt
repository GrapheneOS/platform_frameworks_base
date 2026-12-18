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
 * @param reserved cells taken by something else, the folders
 */
class TilePacker(private val columns: Int, private val reserved: List<TileSlot> = emptyList()) {
    private val placed = mutableListOf<TileSlot>()
    private var row = 0
    private var column = 0

    fun isFree(cellRow: Int, cellColumn: Int): Boolean =
        reserved.none { it.covers(cellRow, cellColumn) } &&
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

fun packTiles(
    sizes: List<TileSize>,
    columns: Int,
    reserved: List<TileSlot> = emptyList(),
): List<TileSlot> {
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
    reserved: List<TileSlot> = emptyList(),
): List<List<T>> {
    val pages = mutableListOf<List<T>>()
    var page = mutableListOf<T>()
    var packer = TilePacker(columns, reserved)
    for (item in items) {
        val slot = packer.place(sizeOf(item))
        val isBelowPage = slot.row + slot.height > rows
        val isPageUsed = page.isNotEmpty() || (pages.isEmpty() && reserved.isNotEmpty())
        if (isBelowPage && isPageUsed) {
            pages.add(page)
            page = mutableListOf()
            packer = TilePacker(columns)
            packer.place(sizeOf(item))
        }
        page.add(item)
    }
    if (page.isNotEmpty() || (pages.isEmpty() && reserved.isNotEmpty())) {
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

/** The most folders there are. The first one is the one that was always there. */
const val MAX_FOLDERS = 3

/**
 * The cells of each folder that is on, in order, kept inside the grid. [folders] has a place for
 * each of the [MAX_FOLDERS], and the ones that are off are left out.
 */
fun folderSlots(columns: Int, folders: List<QsFolderModel>): List<TileSlot> =
    folders.filter { it.enabled }.map { folderSlot(columns, it.row, it.column) }

/** Whether two slots take some of the same cells. */
fun TileSlot.overlaps(other: TileSlot): Boolean =
    row < other.row + other.height &&
        other.row < row + height &&
        column < other.column + other.width &&
        other.column < column + width

/**
 * Where a folder that is added goes: the last free place, so that it lands after the others and
 * below the tiles, as far down and to the end as the first page allows. Null when no place is left.
 *
 * @param taken the cells of the folders that are already there
 */
fun lastFreeFolderSlot(columns: Int, taken: List<TileSlot>): TileSlot? {
    val width = minOf(2, columns)
    for (row in MAX_FOLDER_ROW downTo 0) {
        for (column in (columns - width) downTo 0) {
            val slot = TileSlot(row, column, width, 2)
            if (taken.none { it.overlaps(slot) }) return slot
        }
    }
    return null
}
