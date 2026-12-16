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

package com.android.systemui.qs.panels.ui.compose

import android.content.ClipData
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import com.android.systemui.common.ui.compose.gestures.detectDragGesturesByPointerType
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec

/** Holds the [TileSpec] of the tile being moved and receives drag and drop events. */
interface DragAndDropState {
    val draggedCell: SizedTile<EditTileViewModel>?
    val isDraggedCellRemovable: Boolean
    val draggedPosition: Offset
    val dragInProgress: Boolean
    val dragType: DragType?

    fun isMoving(tileSpec: TileSpec): Boolean

    fun onStarted(cell: SizedTile<EditTileViewModel>, dragType: DragType)

    fun onTargeting(target: Int, insertAfter: Boolean)

    fun onMoved(offset: Offset)

    fun movedOutOfBounds()

    fun onDrop()
}

/** The folder drawn over the tile grid, which gets the drags that are over it. */
interface FolderDropTarget {
    /** Whether [position], relative to the root, is on the folder. */
    fun contains(position: Offset): Boolean

    fun onHover(isHovered: Boolean)

    fun onDrop(tileSpec: TileSpec, position: Offset)
}

enum class DragType {
    Add,
    Move,
}

/**
 * Registers a composable as a [DragAndDropTarget] to receive drop events. Use this outside the tile
 * grid to catch out of bounds drops.
 *
 * @param dragAndDropState The [DragAndDropState] using the tiles list
 * @param onDrop Action to be executed when a [TileSpec] is dropped on the composable
 */
@Composable
fun Modifier.dragAndDropRemoveZone(
    dragAndDropState: DragAndDropState,
    onDrop: (TileSpec, removalEnabled: Boolean) -> Unit,
): Modifier {
    val target =
        remember(dragAndDropState) {
            object : DragAndDropTarget {
                override fun onMoved(event: DragAndDropEvent) {
                    dragAndDropState.onMoved(event.toOffset())
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    return dragAndDropState.draggedCell?.let {
                        onDrop(it.tile.tileSpec, dragAndDropState.isDraggedCellRemovable)
                        dragAndDropState.onDrop()
                        true
                    } ?: false
                }
            }
        }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            event.mimeTypes().contains(QsDragAndDrop.TILESPEC_MIME_TYPE)
        },
        target = target,
    )
}

/**
 * Registers a tile list as a [DragAndDropTarget] to receive drop events. Use this on the lazy tile
 * grid to receive drag and drops events.
 *
 * @param cellAt The index of the cell at a position relative to the list, and whether a tile
 *   dropped there goes after it
 * @param contentOffset The [Offset] of the tile list
 * @param dragAndDropState The [DragAndDropState] using the tiles list
 * @param onDrop Callback when a tile is dropped
 * @param folder The folder drawn over the grid, if there is one
 */
@Composable
fun Modifier.dragAndDropTileList(
    cellAt: (Offset) -> Pair<Int, Boolean>?,
    contentOffset: () -> Offset,
    dragAndDropState: DragAndDropState,
    folder: FolderDropTarget? = null,
    onDrop: (TileSpec) -> Unit,
): Modifier {
    val target =
        remember(dragAndDropState, folder) {
            object : DragAndDropTarget {
                private var isOverFolder = false

                private fun setOverFolder(value: Boolean) {
                    if (isOverFolder != value) {
                        isOverFolder = value
                        folder?.onHover(value)
                    }
                }

                override fun onEnded(event: DragAndDropEvent) {
                    // Drop the tile if the drag ended with a cell still marked as dragged. This can
                    // happen if no other drag listeners consumed the drop event.
                    onDropInternal()
                    setOverFolder(false)
                }

                override fun onExited(event: DragAndDropEvent) {
                    setOverFolder(false)
                    if (!dragAndDropState.isDraggedCellRemovable) return
                    dragAndDropState.movedOutOfBounds()
                }

                override fun onMoved(event: DragAndDropEvent) {
                    val offset = event.toOffset()

                    if (folder?.contains(offset) == true) {
                        if (!isOverFolder) {
                            // Take the placeholder out of the grid
                            dragAndDropState.movedOutOfBounds()
                            setOverFolder(true)
                        }
                        dragAndDropState.onMoved(offset)
                        return
                    }
                    setOverFolder(false)
                    dragAndDropState.onMoved(offset)

                    // Drag offset relative to the list's top left corner
                    val relativeDragOffset = offset - contentOffset()
                    cellAt(relativeDragOffset)?.let { (index, insertAfter) ->
                        dragAndDropState.onTargeting(index, insertAfter)
                    }
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    val offset = event.toOffset()
                    val spec = dragAndDropState.draggedCell?.tile?.tileSpec
                    if (spec != null && folder?.contains(offset) == true) {
                        dragAndDropState.movedOutOfBounds()
                        folder.onDrop(spec, offset)
                        dragAndDropState.onDrop()
                        setOverFolder(false)
                        return true
                    }
                    return onDropInternal()
                }

                private fun onDropInternal(): Boolean {
                    return dragAndDropState.draggedCell?.let {
                        onDrop(it.tile.tileSpec)
                        dragAndDropState.onDrop()
                        true
                    } ?: false
                }
            }
        }
    return dragAndDropTarget(
        target = target,
        shouldStartDragAndDrop = { event ->
            event.mimeTypes().contains(QsDragAndDrop.TILESPEC_MIME_TYPE)
        },
    )
}

private fun DragAndDropEvent.toOffset(): Offset {
    return toAndroidDragEvent().run { Offset(x, y) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.dragAndDropTileSource(
    sizedTile: SizedTile<EditTileViewModel>,
    dragAndDropState: DragAndDropState,
    dragType: DragType,
    isImmediateMouseDragEnabled: Boolean,
    onDragStart: () -> Unit,
): Modifier {
    val dragState by rememberUpdatedState(dragAndDropState)
    @Suppress("DEPRECATION") // b/368361871
    return dragAndDropSource(
        block = {
            val onDragStartAction = {
                check(!dragState.dragInProgress)

                dragState.onStarted(sizedTile, dragType)
                onDragStart()

                // The tilespec from the ClipData transferred isn't actually needed as we're
                // moving a tile within the same application. We're using a custom MIME type to
                // limit the drag event to QS.
                startTransfer(
                    DragAndDropTransferData(
                        ClipData(
                            QsDragAndDrop.CLIPDATA_LABEL,
                            arrayOf(QsDragAndDrop.TILESPEC_MIME_TYPE),
                            ClipData.Item(sizedTile.tile.tileSpec.spec),
                        ),
                        flags = View.DRAG_FLAG_OPAQUE,
                    )
                )
            }

            val onDragEndAction = {
                check(dragState.dragInProgress)

                // onDragEnd is only called if the drag is ended before a drag and drop session
                // is started. In this case, we clear the drag state.
                dragState.onDrop()
            }

            if (isImmediateMouseDragEnabled) {
                detectDragGesturesByPointerType(
                    onDragStart = { _, _ -> onDragStartAction() },
                    onDragEnd = onDragEndAction,
                )
            } else {
                detectDragGesturesAfterLongPress(
                    onDragStart = { _ -> onDragStartAction() },
                    onDrag = { _, _ -> },
                    onDragEnd = onDragEndAction,
                )
            }
        }
    )
}

private object QsDragAndDrop {
    const val CLIPDATA_LABEL = "tilespec"
    const val TILESPEC_MIME_TYPE = "qstile/tilespec"
}
