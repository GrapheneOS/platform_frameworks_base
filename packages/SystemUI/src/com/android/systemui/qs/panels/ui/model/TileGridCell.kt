/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.qs.panels.ui.model

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Immutable
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.shared.model.TilePacker
import com.android.systemui.qs.panels.shared.model.TileSize
import com.android.systemui.qs.panels.shared.model.folderSlot
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.shared.model.CategoryAndName

/** Represents an item from a grid associated with a row and a span */
sealed interface GridCell {
    val row: Int
    val column: Int
    val span: GridItemSpan
}

/**
 * Represents a [EditTileViewModel] from a grid associated with a tile format and the row and column
 * it's positioned at
 */
@Immutable
data class TileGridCell(
    override val tile: EditTileViewModel,
    override val row: Int,
    override val width: Int,
    override val span: GridItemSpan = GridItemSpan(width),
    override val column: Int,
    override val height: Int = 1,
) : GridCell, SizedTile<EditTileViewModel>, CategoryAndName by tile {
    val key: String = "${tile.tileSpec.spec}-$row"

    constructor(
        sizedTile: SizedTile<EditTileViewModel>,
        row: Int,
        column: Int,
    ) : this(
        tile = sizedTile.tile,
        row = row,
        column = column,
        width = sizedTile.width,
        height = sizedTile.height,
    )
}

/** Represents an empty space used to fill incomplete rows. Will always display as a 1x1 tile */
@Immutable
data class SpacerGridCell(
    override val row: Int,
    override val span: GridItemSpan = GridItemSpan(1),
    override val column: Int = 0,
) : GridCell

/**
 * Generates a list of [GridCell] from a list of [SizedTile], in reading order
 *
 * Packs the tiles with their width and height, and fills each free cell with a [SpacerGridCell]
 *
 * @param folderSpan The columns the folder takes at the start of the first rows, 0 without folder
 */
fun List<SizedTile<EditTileViewModel>>.toGridCells(
    columns: Int,
    folderSpan: Int = 0,
): List<GridCell> {
    val reserved = if (folderSpan > 0) folderSlot(columns) else null
    val packer = TilePacker(columns, reserved)
    val tileCells = map {
        val slot = packer.place(TileSize(it.width, it.height))
        TileGridCell(
            tile = it.tile,
            row = slot.row,
            width = slot.width,
            column = slot.column,
            height = slot.height,
        )
    }
    // The rows of the folder are there even with no tile beside it
    val rows = maxOf(tileCells.maxOfOrNull { it.row + it.height } ?: 0, reserved?.height ?: 0)
    val spacers = buildList {
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                if (packer.isFree(row, column)) {
                    add(SpacerGridCell(row = row, column = column))
                }
            }
        }
    }
    return (tileCells + spacers).sortedWith(compareBy({ it.row }, { it.column }))
}
