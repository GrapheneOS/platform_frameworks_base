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

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.android.systemui.qs.panels.shared.model.TileSlot
import com.android.systemui.qs.panels.shared.model.rowCount
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import kotlin.math.roundToInt

/**
 * A grid of tiles of any width and height, each at its [TileSlot].
 *
 * @param squishiness shrinks the rows, as tiles do with their height
 * @param content one [PackedCell] for each of the [slots], in the same order
 */
@Composable
fun PackedTileGrid(
    slots: List<TileSlot>,
    columns: Int,
    columnSpacing: Dp,
    rowSpacing: Dp,
    squishiness: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val rowHeight = TileHeight
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val columnGap = columnSpacing.roundToPx()
        val rowGap = rowSpacing.roundToPx()
        val cellHeight = rowHeight.roundToPx()
        val cellWidth = (constraints.maxWidth - columnGap * (columns - 1)) / columns
        val squish = squishiness()

        val placeables =
            measurables.mapIndexed { index, measurable ->
                val slot = slots[index]
                val width = cellWidth * slot.width + columnGap * (slot.width - 1)
                val height = cellHeight * slot.height + rowGap * (slot.height - 1)
                measurable.measure(
                    Constraints(minWidth = width, maxWidth = width, maxHeight = height)
                )
            }
        val rows = rowCount(slots)
        val gridHeight =
            if (rows == 0) 0 else ((cellHeight * rows + rowGap * (rows - 1)) * squish).roundToInt()

        layout(constraints.maxWidth, gridHeight) {
            placeables.forEachIndexed { index, placeable ->
                val slot = slots[index]
                placeable.placeRelative(
                    x = slot.column * (cellWidth + columnGap),
                    y = (slot.row * (cellHeight + rowGap) * squish).roundToInt(),
                )
            }
        }
    }
}

/** One item of a [PackedTileGrid]. */
@Composable
fun PackedCell(content: @Composable () -> Unit) {
    Box(propagateMinConstraints = true) { content() }
}

/** The height of a tile spanning [rows]. */
@Composable
fun tileHeightFor(rows: Int, rowSpacing: Dp): Dp = TileHeight * rows + rowSpacing * (rows - 1)
