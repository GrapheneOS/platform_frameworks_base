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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.systemui.qs.panels.shared.model.TileSlot
import com.android.systemui.qs.panels.shared.model.rowCount
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Tells the grid when its panel is opening, for the tiles to appear one after the other.
 *
 * @param isShown whether the panel is open or on its way
 * @param isSettled whether the panel is open and at rest
 */
@Stable class QsTileReveal(val isShown: () -> Boolean, val isSettled: () -> Boolean)

val LocalQsTileReveal = staticCompositionLocalOf<QsTileReveal?> { null }

/** How much of its place in the grid an item fills, leaving the rest as space around it. */
private const val ItemScale = .9f
private const val RevealStaggerMillis = 30L
private const val RevealDurationMillis = 180
private const val RevealStartScale = .85f
private val RevealDrop = 20.dp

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
    val reveal = LocalQsTileReveal.current
    // How far each item has appeared, from 0 to 1
    val appearances =
        remember(reveal, slots.size) {
            val isThere =
                reveal == null || Snapshot.withoutReadObservation { reveal.isSettled() }
            List(slots.size) { Animatable(if (isThere) 1f else 0f) }
        }
    // The position of each item when reading the grid from the top, row by row
    val order =
        remember(slots) {
            val sorted =
                slots.indices.sortedWith(compareBy({ slots[it].row }, { slots[it].column }))
            IntArray(slots.size).also { ranks ->
                sorted.forEachIndexed { rank, index -> ranks[index] = rank }
            }
        }
    val currentOrder by rememberUpdatedState(order)
    LaunchedEffect(reveal, appearances) {
        if (reveal == null) return@LaunchedEffect
        snapshotFlow { reveal.isShown() }
            .collectLatest { isShown ->
                if (!isShown) {
                    appearances.forEach { it.snapTo(0f) }
                } else {
                    coroutineScope {
                        appearances.forEachIndexed { index, appearance ->
                            if (appearance.value < 1f) {
                                launch {
                                    delay(currentOrder[index] * RevealStaggerMillis)
                                    appearance.animateTo(1f, tween(RevealDurationMillis))
                                }
                            }
                        }
                    }
                }
            }
    }
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val columnGap = columnSpacing.roundToPx()
        val rowGap = rowSpacing.roundToPx()
        val cellHeight = rowHeight.roundToPx()
        val cellWidth = (constraints.maxWidth - columnGap * (columns - 1)) / columns
        val squish = squishiness()
        // The same space around every item, whatever its size, keeps their edges in line
        val insetX = (cellWidth * (1 - ItemScale) / 2).roundToInt()
        val insetY = (cellHeight * (1 - ItemScale) / 2).roundToInt()

        val placeables =
            measurables.mapIndexed { index, measurable ->
                val slot = slots[index]
                val width = cellWidth * slot.width + columnGap * (slot.width - 1)
                val height = cellHeight * slot.height + rowGap * (slot.height - 1)
                measurable.measure(
                    Constraints(
                        minWidth = width - insetX * 2,
                        maxWidth = width - insetX * 2,
                        maxHeight = height - insetY * 2,
                    )
                )
            }
        val rows = rowCount(slots)
        val gridHeight =
            if (rows == 0) 0 else ((cellHeight * rows + rowGap * (rows - 1)) * squish).roundToInt()

        layout(constraints.maxWidth, gridHeight) {
            placeables.forEachIndexed { index, placeable ->
                val slot = slots[index]
                placeable.placeRelativeWithLayer(
                    x = slot.column * (cellWidth + columnGap) + insetX,
                    y = ((slot.row * (cellHeight + rowGap) + insetY) * squish).roundToInt(),
                ) {
                    // Read in the layer, so animating doesn't lay out or recompose again
                    val shown = appearances.getOrNull(index)?.value ?: 1f
                    val scale = RevealStartScale + (1 - RevealStartScale) * shown
                    alpha = shown
                    scaleX = scale
                    scaleY = scale
                    translationY = -(1 - shown) * RevealDrop.toPx()
                }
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
