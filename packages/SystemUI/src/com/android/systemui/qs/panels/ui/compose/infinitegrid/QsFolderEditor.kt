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

@file:OptIn(ExperimentalFoundationApi::class)

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.qs.panels.shared.flags.QsImmediateMouseDrag
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.ui.compose.DragType
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.FolderDropTarget
import com.android.systemui.qs.panels.ui.compose.dragAndDropTileSource
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.compose.selection.selectableTile
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.res.R

private val EditFolderCornerRadius = 28.dp

/** Where the folder of edit mode and its tiles are on screen, to handle what is dragged on it. */
class FolderEditorState : FolderDropTarget {
    var isHovered by mutableStateOf(false)
        private set

    var bounds: Rect? = null
    var tileCount = 0
    var onTileDropped: (TileSpec, Int) -> Unit = { _, _ -> }
    private val slots = arrayOfNulls<Rect>(QsFolderModel.CAPACITY)

    fun setSlotBounds(index: Int, rect: Rect) {
        slots[index] = rect
    }

    override fun contains(position: Offset): Boolean = bounds?.contains(position) == true

    override fun onHover(isHovered: Boolean) {
        this.isHovered = isHovered
    }

    override fun onDrop(tileSpec: TileSpec, position: Offset) {
        // The tile under the drop position, or the end of the folder if there is none
        val index =
            (0 until tileCount).firstOrNull { slots[it]?.contains(position) == true } ?: tileCount
        onTileDropped(tileSpec, index)
    }
}

/**
 * The folder in edit mode, at its size in quick settings. Tiles can be dragged within it and to and
 * from the grid, selected to be removed, or placed by tapping while in placement mode. A tile
 * dragged over it is previewed in the spot it would take.
 */
@Composable
fun QsFolderEditor(
    state: FolderEditorState,
    tiles: List<EditTileViewModel>,
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    onEditAction: (EditAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    state.tileCount = tiles.size
    val incoming =
        listState.draggedCell?.tile?.takeIf { dragged ->
            state.isHovered &&
                tiles.size < QsFolderModel.CAPACITY &&
                tiles.none { it.tileSpec == dragged.tileSpec }
        }
    val places = QsFolderModel.places(if (incoming != null) tiles + incoming else tiles)

    FolderFrame(
        placeSizes = places.map { it.size },
        background = LocalAndroidColorScheme.current.surfaceEffect1,
        modifier =
            modifier
                .onGloballyPositioned { state.bounds = it.boundsInRoot() }
                .border(
                    2.dp,
                    MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(EditFolderCornerRadius),
                )
                .sysuiResTag(FOLDER_EDITOR_TEST_TAG),
    ) { place, position, isSplit ->
        val index = QsFolderModel.indexAt(place, position)
        val tile = places[place].getOrNull(position)
        val iconSize = if (isSplit) CompactIconSize else CommonTileDefaults.SmallTileIconSize
        when {
            tile == null -> EmptySlot(index, selectionState, onEditAction, Modifier.fillMaxSize())
            tile === incoming -> IncomingSlot(tile, iconSize, Modifier.fillMaxSize())
            else ->
                key(tile.tileSpec) {
                    FilledSlot(
                        tile = tile,
                        iconSize = iconSize,
                        placeNumber = place + 1,
                        positionNumber = position + 1,
                        listState = listState,
                        selectionState = selectionState,
                        onEditAction = onEditAction,
                        modifier =
                            Modifier.fillMaxSize().onGloballyPositioned {
                                state.setSlotBounds(index, it.boundsInRoot())
                            },
                    )
                }
        }
    }
}

/** Where a tile dragged over the folder would go. */
@Composable
private fun IncomingSlot(tile: EditTileViewModel, iconSize: Dp, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(accent.copy(alpha = .3f))
                .border(2.dp, accent, RoundedCornerShape(percent = 50)),
    ) {
        SmallTileContent(
            iconProvider = { tile.icon },
            color = MaterialTheme.colorScheme.onSurface,
            animateToEnd = true,
            size = { iconSize },
        )
    }
}

@Composable
private fun EmptySlot(
    slot: Int,
    selectionState: MutableSelectionState,
    onEditAction: (EditAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.qs_folder_empty_slot, slot + 1)
    val placeLabel = stringResource(R.string.accessibility_qs_edit_place_tile_action)
    Box(
        modifier
            .clip(RoundedCornerShape(percent = 50))
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = .2f),
                RoundedCornerShape(percent = 50),
            )
            .thenIf(selectionState.placementEnabled) {
                Modifier.clickable(onClickLabel = placeLabel) {
                    selectionState.selection?.let {
                        onEditAction(EditAction.MoveToFolder(it, slot))
                    }
                    selectionState.exitPlacementMode()
                }
            }
            .clearAndSetSemantics {
                contentDescription = description
                if (selectionState.placementEnabled) {
                    onClick(label = placeLabel) {
                        selectionState.selection?.let {
                            onEditAction(EditAction.MoveToFolder(it, slot))
                        }
                        selectionState.exitPlacementMode()
                        true
                    }
                }
            }
    )
}

@Composable
private fun FilledSlot(
    tile: EditTileViewModel,
    iconSize: Dp,
    placeNumber: Int,
    positionNumber: Int,
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    onEditAction: (EditAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = tile.tileSpec
    val isMoving = listState.isMoving(spec)
    val isSelected = selectionState.selection == spec
    val position = stringResource(R.string.qs_folder_slot_position, placeNumber, positionNumber)
    val selectLabel = stringResource(R.string.accessibility_qs_edit_select)
    val moveOutLabel = stringResource(R.string.qs_folder_move_out)
    val placementLabel = stringResource(R.string.accessibility_qs_edit_enable_placement_mode)

    val selectionColor = MaterialTheme.colorScheme.primary
    val dragSourceModifier =
        if (!listState.dragInProgress || isMoving) {
            Modifier.dragAndDropTileSource(
                sizedTile =
                    SizedTileImpl(
                        tile,
                        if (spec in listState.largeTilesSpecs) listState.largeTilesSpan else 1,
                    ),
                dragAndDropState = listState,
                dragType = DragType.Move,
                isImmediateMouseDragEnabled = QsImmediateMouseDrag.isEnabled,
            ) {
                selectionState.select(spec)
            }
        } else {
            Modifier
        }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .clearAndSetSemantics {
                    contentDescription = "${tile.label.text}, $position"
                    selected = isSelected
                    onClick(label = selectLabel) {
                        selectionState.onTap(spec)
                        true
                    }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(moveOutLabel) {
                                onEditAction(
                                    EditAction.InsertTile(spec, listState.tileSpecs().size)
                                )
                                true
                            },
                            CustomAccessibilityAction(placementLabel) {
                                selectionState.enterPlacementMode(spec)
                                true
                            },
                        )
                }
                // Keep the drag source composed while its own drag is in progress
                .then(dragSourceModifier)
                .graphicsLayer { alpha = if (isMoving) .3f else 1f }
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
                .thenIf(isSelected) {
                    Modifier.border(2.dp, selectionColor, RoundedCornerShape(percent = 50))
                }
                .selectableTile(spec, selectionState),
    ) {
        SmallTileContent(
            iconProvider = { tile.icon },
            color = MaterialTheme.colorScheme.onSurface,
            animateToEnd = true,
            size = { iconSize },
        )
    }
}

private const val FOLDER_EDITOR_TEST_TAG = "QsFolderEditor"
