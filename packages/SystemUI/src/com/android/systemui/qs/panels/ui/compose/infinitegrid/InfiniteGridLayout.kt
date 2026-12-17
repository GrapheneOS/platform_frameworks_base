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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.nonInteractiveScrollbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.SliderTiles
import com.android.systemui.qs.panels.shared.model.TileSlot
import com.android.systemui.qs.panels.shared.model.folderSlot
import com.android.systemui.qs.panels.shared.model.packTiles
import com.android.systemui.qs.panels.ui.compose.BounceableInfo
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.PaginatableGridLayout
import com.android.systemui.qs.panels.ui.compose.TileListener
import com.android.systemui.qs.panels.ui.viewmodel.BounceableTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditModeHapticsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.InfiniteGridViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements.toElementKey
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.res.R
import com.android.systemui.shade.domain.interactor.ShadeModeInteractor
import com.android.systemui.shade.shared.flag.DualShadeFlag
import javax.inject.Inject
import kotlinx.coroutines.launch

@SysUISingleton
class InfiniteGridLayout
@Inject
constructor(
    private val detailsViewModel: DetailsViewModel,
    private val iconTilesViewModel: IconTilesViewModel,
    override val viewModelFactory: InfiniteGridViewModel.Factory,
    private val textFeedbackContentViewModelFactory: TextFeedbackContentViewModel.Factory,
    private val tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    private val shadeModeInteractor: ShadeModeInteractor,
    private val editModeHapticsViewModel: EditModeHapticsViewModel,
) : PaginatableGridLayout {

    @Composable
    override fun ContentScope.TileGrid(
        tiles: List<TileViewModel>,
        modifier: Modifier,
        listening: () -> Boolean,
        enableRevealEffect: Boolean,
    ) {
        val viewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.TileGrid") {
                viewModelFactory.create()
            }

        val context = LocalContext.current
        val textFeedbackViewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.TileGrid", key = context) {
                textFeedbackContentViewModelFactory.create(context)
            }

        val columns = viewModel.columnsWithMediaViewModel.columns
        val largeTilesSpan = viewModel.columnsWithMediaViewModel.largeSpan
        val largeTiles by viewModel.iconTilesViewModel.largeTilesState
        val squishiness by viewModel.squishinessViewModel.squishiness.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        val folder = viewModel.folder
        val shapes = viewModel.shapes
        val showFolder = folder.enabled && LocalIsFirstQsPage.current
        val folderTiles =
            remember(tiles, folder) {
                if (folder.enabled) {
                    val bySpec = tiles.associateBy { it.spec }
                    folder.tiles.mapNotNull { bySpec[it] }
                } else {
                    emptyList()
                }
            }
        // Tiles or their sizes may be updated while this is composed, so listen to any changes
        val gridTiles =
            remember(tiles, folderTiles) {
                val folderSpecs = folderTiles.map { it.spec }.toSet()
                tiles.filter { it.spec !in folderSpecs }
            }
        val reserved =
            if (showFolder) folderSlot(columns, folder.row, folder.column) else null
        val slots =
            remember(gridTiles, reserved, columns, largeTiles, largeTilesSpan, shapes) {
                packTiles(
                    gridTiles.map { shapes.sizeOf(it.spec, it.spec in largeTiles, largeTilesSpan) },
                    columns,
                    reserved,
                )
            }
        val bounceables = remember(gridTiles) { List(gridTiles.size) { BounceableTileViewModel() } }
        val columnSpacing = dimensionResource(R.dimen.qs_tile_margin_horizontal)
        val rowSpacing = dimensionResource(R.dimen.qs_tile_margin_vertical)

        PackedTileGrid(
            slots = listOfNotNull(reserved) + slots,
            columns = columns,
            columnSpacing = columnSpacing,
            rowSpacing = rowSpacing,
            squishiness = { squishiness },
            modifier = modifier,
        ) {
            if (showFolder) {
                PackedCell {
                    QsFolder(
                        tiles = folderTiles,
                        rowSpacing = rowSpacing,
                        squishiness = { squishiness },
                        tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                        detailsViewModel = detailsViewModel,
                        requestToggleTextFeedback = textFeedbackViewModel::requestShowFeedback,
                    )
                }
            }
            gridTiles.forEachIndexed { index, tileViewModel ->
                key(tileViewModel.spec) {
                    val slot = slots[index]
                    PackedCell {
                        Element(tileViewModel.spec.toElementKey(enableRevealEffect), Modifier) {
                            if (SliderTiles.isSlider(tileViewModel.spec)) {
                                SliderGridTile(
                                    spec = tileViewModel.spec,
                                    vertical = slot.height > 1,
                                    viewModel = viewModel,
                                    modifier =
                                        Modifier.height(tileHeightFor(slot.height, rowSpacing))
                                            .verticalSquish { squishiness },
                                )
                            } else {
                                val isTall = slot.height > 1
                                Tile(
                                    tile = tileViewModel,
                                    iconOnly = slot.width == 1,
                                    tall = isTall,
                                    height = tileHeightFor(slot.height, rowSpacing),
                                    squishiness = { squishiness },
                                    tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                                    coroutineScope = scope,
                                    bounceableInfo =
                                        bounceables.bounceableInfo(slots, index, columns),
                                    detailsViewModel = detailsViewModel,
                                    isVisible = listening,
                                    requestToggleTextFeedback =
                                        textFeedbackViewModel::requestShowFeedback,
                                    enableRevealEffect = enableRevealEffect,
                                )
                            }
                        }
                    }
                }
            }
        }

        TileListener(tiles, listening)
    }

    @Composable
    override fun EditTileGrid(
        tiles: List<EditTileViewModel>,
        modifier: Modifier,
        onAddTile: (TileSpec, Int) -> Unit,
        onRemoveTile: (TileSpec) -> Unit,
        onSetTiles: (List<TileSpec>) -> Unit,
        onStopEditing: () -> Unit,
    ) {
        val viewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.EditTileGrid") {
                viewModelFactory.create()
            }
        val showDualShadeScrollbar =
            shadeModeInteractor.isDualShade &&
                booleanResource(R.bool.config_enableScrollbarInDualShadeQSEditMode)
        val dualShadeHorizontalPadding = QuickSettingsShade.Dimensions.HorizontalPadding

        val scrollbarModifierFactory: (@Composable (ScrollState) -> Modifier)? =
            remember(showDualShadeScrollbar, dualShadeHorizontalPadding) {
                if (showDualShadeScrollbar) {
                    @Composable { scrollState: ScrollState ->
                        val scrollIndicatorState = scrollState.scrollIndicatorState
                        if (scrollIndicatorState != null) {
                            Modifier.nonInteractiveScrollbar(
                                    state = scrollIndicatorState,
                                    orientation = Orientation.Vertical,
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.secondaryContainer,
                                    thickness = 4.dp,
                                    isFadeEnabled = false,
                                )
                                .padding(horizontal = dualShadeHorizontalPadding)
                        } else {
                            Modifier
                        }
                    }
                } else {
                    null
                }
            }
        // If the scrollbar is enabled, the horizontal padding is not set in the container so that
        // to position the scrollbar at the edge. Therefore, we need to add the horizontal padding
        // to the top bar.
        val topBarModifier =
            remember(showDualShadeScrollbar, dualShadeHorizontalPadding) {
                if (showDualShadeScrollbar) {
                    Modifier.padding(horizontal = dualShadeHorizontalPadding)
                } else {
                    Modifier
                }
            }
        val isLayoutModeEnabled = viewModel.isLayoutModeEnabled
        val layoutTabViewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.EditTileGrid") {
                viewModel.editModeLayoutTabViewModelFactory.create(
                    isDualShade = shadeModeInteractor.isDualShade
                )
            }
        val columnsViewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.EditTileGrid") {
                viewModel.columnsWithMediaViewModelFactory.createWithoutMediaTracking()
            }
        val snapshotViewModel =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.snapshotViewModelFactory.create()
            }
        val topBarActionsViewModel =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.editTopBarActionsViewModelFactory.create()
            }
        val scrollState = rememberScrollState()
        val coroutineScope = rememberCoroutineScope()
        val dialogDelegate =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.resetDialogDelegateFactory.create {
                    // Clear the stack of snapshots on reset
                    snapshotViewModel.clearStack()

                    // Automatically scroll to the top on reset
                    coroutineScope.launch { scrollState.animateScrollTo(0) }
                }
            }
        val showDualShadeSetting =
            DualShadeFlag.isEnabled &&
                LocalResources.current.getBoolean(
                    com.android.settingslib.R.bool.config_useDualShadeSetting
                )
        val actions =
            remember(topBarActionsViewModel, showDualShadeSetting) {
                topBarActionsViewModel.actions(showDualShadeSetting).toMutableStateList()
            }
        val columns = columnsViewModel.columns
        val largeTilesSpan = columnsViewModel.largeSpan
        val largeTiles by viewModel.iconTilesViewModel.largeTilesState

        val currentTiles by rememberUpdatedState(tiles.filter { it.isCurrent })
        val folder = viewModel.folder
        val currentBySpec = currentTiles.associateBy { it.tileSpec }
        val folderTiles =
            if (folder.enabled) folder.tiles.mapNotNull { currentBySpec[it] } else emptyList()
        val folderSpecs = folderTiles.map { it.tileSpec }.toSet()
        // The grid holds the current tiles that aren't in the folder
        val gridTiles by rememberUpdatedState(currentTiles.filter { it.tileSpec !in folderSpecs })
        val shapes = viewModel.shapes
        val editFolderSlot =
            if (folder.enabled) folderSlot(columns, folder.row, folder.column) else null
        val listState =
            remember(columns, largeTilesSpan, isLayoutModeEnabled, folder.enabled) {
                EditTileListState(
                    gridTiles,
                    largeTiles,
                    columns = columns,
                    largeTilesSpan = largeTilesSpan,
                    hapticsViewModel = editModeHapticsViewModel.takeIf { isLayoutModeEnabled },
                    initialFolderSlot = editFolderSlot,
                    initialShapes = shapes,
                )
            }
        LaunchedEffect(listState, editFolderSlot) { listState.moveFolder(editFolderSlot) }
        LaunchedEffect(listState, gridTiles, largeTiles, shapes) {
            listState.updateTiles(gridTiles, largeTiles, shapes)
        }

        DefaultEditTileGrid(
            listState = listState,
            allTiles = tiles,
            modifier = modifier,
            scrollState = scrollState,
            snapshotViewModel = snapshotViewModel,
            onStopEditing = onStopEditing,
            topBarActions = actions,
            useSingleLineTopBar = shadeModeInteractor.isDualShade,
            isLayoutModeEnabled = isLayoutModeEnabled,
            layoutTabViewModel = layoutTabViewModel,
            layoutTabComposer = viewModel.editModeLayoutTabComposer,
            editModeTabsComposer = viewModel.editModeTabsComposer,
            scrollbarModifierFactory = scrollbarModifierFactory,
            topBarModifier = topBarModifier,
            folderEnabled = folder.enabled,
            folderTiles = folderTiles,
            showFolderToggle = true,
        ) { action ->
            val currentSpecs = currentTiles.map { it.tileSpec }
            // Opening the dialog doesn't require a snapshot
            if (action != EditAction.ResetGrid) {
                snapshotViewModel.takeSnapshot(currentSpecs, largeTiles)
            }
            // Read the stored folder, as the one in composition may lag behind quick changes
            val storedFolder = viewModel.folderInteractor.currentFolder()

            // Stores the new folder, then orders the current tiles to match it
            fun commit(newFolder: QsFolderModel, specs: List<TileSpec>) {
                viewModel.folderInteractor.setFolder(newFolder)
                onSetTiles(newFolder.arrange(specs))
            }

            when (action) {
                is EditAction.AddTile -> {
                    onAddTile(action.tileSpec, listState.tileSpecs().size)
                }
                is EditAction.InsertTile -> {
                    if (storedFolder.enabled) {
                        val grid = listState.tileSpecs().toMutableList()
                        grid.remove(action.tileSpec)
                        grid.add(action.position.coerceIn(0, grid.size), action.tileSpec)
                        val newFolder = storedFolder.remove(listOf(action.tileSpec))
                        commit(newFolder, grid + newFolder.tiles.filter { it in currentSpecs })
                    } else {
                        onAddTile(action.tileSpec, action.position)
                    }
                }
                is EditAction.RemoveTile -> {
                    viewModel.folderInteractor.setFolder(
                        storedFolder.remove(listOf(action.tileSpec))
                    )
                    onRemoveTile(action.tileSpec)
                }
                is EditAction.MoveToFolder -> {
                    val specs = (currentSpecs + action.tileSpec).distinct()
                    val newFolder = storedFolder.retain(specs).insert(action.tileSpec, action.index)
                    if (action.tileSpec !in newFolder.tiles) {
                        // The folder is full: put back a grid tile the drag had taken out
                        listState.updateTiles(gridTiles, largeTiles)
                    }
                    commit(newFolder, specs)
                }
                is EditAction.MoveFolder -> {
                    viewModel.folderInteractor.setFolder(
                        storedFolder.copy(row = action.row, column = action.column)
                    )
                }
                is EditAction.SetFolderEnabled -> {
                    // A removed folder leaves its tiles at the end of the grid
                    viewModel.folderInteractor.setFolder(QsFolderModel(enabled = action.enabled))
                }
                is EditAction.SetTiles -> {
                    if (storedFolder.enabled) {
                        // These are the tiles of the grid, so any of them has left the folder
                        val newFolder = storedFolder.remove(action.tileSpecs)
                        commit(
                            newFolder,
                            action.tileSpecs + newFolder.tiles.filter { it in currentSpecs },
                        )
                    } else {
                        onSetTiles(action.tileSpecs)
                    }
                }
                EditAction.ResetGrid -> {
                    dialogDelegate.showDialog()
                }
                is EditAction.ResizeTile -> {
                    // Growing in width ends growing in height
                    val stored = viewModel.shapesInteractor.currentShapes()
                    viewModel.shapesInteractor.setShapes(
                        stored.with(action.tileSpec, isTall = false, isLong = false)
                    )
                    iconTilesViewModel.resize(action.tileSpec, action.toIcon)
                }
                is EditAction.SetShape -> {
                    val stored = viewModel.shapesInteractor.currentShapes()
                    viewModel.shapesInteractor.setShapes(
                        stored.with(action.tileSpec, action.isTall, action.isLong)
                    )
                    if (!SliderTiles.isSlider(action.tileSpec)) {
                        iconTilesViewModel.resize(action.tileSpec, toIcon = !action.isWide)
                    }
                }
            }
        }
    }
}

/** Draws the slider of [spec]. */
@Composable
private fun SliderGridTile(
    spec: TileSpec,
    vertical: Boolean,
    viewModel: InfiniteGridViewModel,
    modifier: Modifier = Modifier,
) {
    if (spec == SliderTiles.BRIGHTNESS) {
        BrightnessSliderTile(viewModel.brightnessSliderViewModelFactory, vertical, modifier)
    } else {
        VolumeSliderTile(viewModel.volumeSliderViewModelFactory, vertical, modifier)
    }
}

/** Tiles one row high bounce against the ones right next to them. */
private fun List<BounceableTileViewModel>.bounceableInfo(
    slots: List<TileSlot>,
    index: Int,
    columns: Int,
): BounceableInfo {
    val slot = slots[index]
    fun neighbor(other: Int, touches: (TileSlot) -> Boolean): BounceableTileViewModel? =
        getOrNull(other)?.takeIf {
            val otherSlot = slots[other]
            slot.height == 1 &&
                otherSlot.height == 1 &&
                otherSlot.row == slot.row &&
                touches(otherSlot)
        }
    return BounceableInfo(
        bounceable = this[index],
        previousTile = neighbor(index - 1) { it.column + it.width == slot.column },
        nextTile = neighbor(index + 1) { slot.column + slot.width == it.column },
        bounceEnd = slot.height == 1 && slot.column + slot.width < columns,
    )
}
