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
import androidx.compose.runtime.collectAsState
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
import com.android.systemui.qs.panels.shared.model.MEDIA_MAX_WIDTH
import com.android.systemui.qs.panels.shared.model.MEDIA_MIN_WIDTH
import com.android.systemui.qs.panels.shared.model.MediaPlayerTile
import com.android.systemui.qs.panels.shared.model.SliderTiles
import com.android.systemui.qs.panels.shared.model.TileSlot
import com.android.systemui.qs.panels.shared.model.folderSlot
import com.android.systemui.qs.panels.shared.model.lastFreeFolderSlot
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
import com.android.systemui.qs.tiles.UsbPortTile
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
    private val mediaViewModelFactory: com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel.Factory,
    private val mediaCarouselInteractor:
        com.android.systemui.media.controls.domain.pipeline.interactor.MediaCarouselInteractor,
    @javax.inject.Named(com.android.systemui.media.dagger.MediaModule.QS_PANEL)
    private val qsMediaHost: com.android.systemui.media.controls.ui.view.MediaHost,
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

        val folders = viewModel.folders
        val shapes = viewModel.shapes
        val isFirstPage = LocalIsFirstQsPage.current
        // The folders that are on, with their tiles
        val onFolders = remember(folders) { folders.filter { it.enabled } }
        val folderTilesByFolder =
            remember(tiles, onFolders) {
                val bySpec = tiles.associateBy { it.spec }
                onFolders.map { folder -> folder.tiles.mapNotNull { bySpec[it] } }
            }
        val folderTiles = remember(folderTilesByFolder) { folderTilesByFolder.flatten() }
        // Tiles or their sizes may be updated while this is composed, so listen to any changes
        // "Media player size" in Settings: the player is a tile of the grid only for the size of
        // four tiles, otherwise it is a single row above the tiles, or hidden
        val mediaStyle = rememberQsMediaStyle()
        // A paused player is still a player: it has to stay, to be resumed
        val hasMedia by mediaCarouselInteractor.hasAnyMedia.collectAsState()
        val gridTiles =
            remember(tiles, folderTiles, mediaStyle) {
                val folderSpecs = folderTiles.map { it.spec }.toSet()
                tiles.filter {
                    it.spec !in folderSpecs &&
                        (!MediaPlayerTile.isMedia(it.spec) ||
                            mediaStyle == com.android.systemui.qs.QsMediaPlacement.FULL)
                }
            }
        val reserved =
            if (isFirstPage) onFolders.map { folderSlot(columns, it.row, it.column) }
            else emptyList()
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
            slots = reserved + slots,
            columns = columns,
            columnSpacing = columnSpacing,
            rowSpacing = rowSpacing,
            squishiness = { squishiness },
            modifier = modifier,
        ) {
            if (isFirstPage) {
                // Each folder that is on takes its cells, in the order of the folders
                folderTilesByFolder.forEach { tilesOfFolder ->
                    PackedCell {
                        QsFolder(
                            tiles = tilesOfFolder,
                            rowSpacing = rowSpacing,
                            squishiness = { squishiness },
                            tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                            detailsViewModel = detailsViewModel,
                            requestToggleTextFeedback = textFeedbackViewModel::requestShowFeedback,
                        )
                    }
                }
            }
            gridTiles.forEachIndexed { index, tileViewModel ->
                key(tileViewModel.spec) {
                    val slot = slots[index]
                    PackedCell {
                        Element(tileViewModel.spec.toElementKey(enableRevealEffect), Modifier) {
                            if (MediaPlayerTile.isMedia(tileViewModel.spec)) {
                                MediaGridTile(
                                    viewModelFactory = mediaViewModelFactory,
                                    mediaHost = qsMediaHost,
                                    hasMedia = hasMedia,
                                    height = tileHeightFor(slot.height, rowSpacing),
                                    isSingleRow = slot.height == 1,
                                    modifier = Modifier.verticalSquish { squishiness },
                                )
                            } else if (SliderTiles.isSlider(tileViewModel.spec)) {
                                SliderGridTile(
                                    spec = tileViewModel.spec,
                                    vertical = slot.height > 1,
                                    viewModel = viewModel,
                                    modifier =
                                        Modifier.height(tileHeightFor(slot.height, rowSpacing))
                                            .verticalSquish { squishiness },
                                )
                            } else if (
                                tileViewModel.spec.spec == UsbPortTile.TILE_SPEC &&
                                    (slot.height > 1 || slot.width > 1)
                            ) {
                                UsbPortSegments(
                                    tile = tileViewModel,
                                    vertical = slot.height > 1,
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
        val folders = viewModel.folders
        val currentBySpec = currentTiles.associateBy { it.tileSpec }
        val editFolders =
            folders.map { folder ->
                EditFolder(
                    enabled = folder.enabled,
                    tiles =
                        if (folder.enabled) folder.tiles.mapNotNull { currentBySpec[it] }
                        else emptyList(),
                )
            }
        val folderSpecs = editFolders.flatMap { f -> f.tiles.map { it.tileSpec } }.toSet()
        // The grid holds the current tiles that aren't in a folder
        val gridTiles by rememberUpdatedState(currentTiles.filter { it.tileSpec !in folderSpecs })
        val shapes = viewModel.shapes
        val editFolderSlots =
            folders.map { if (it.enabled) folderSlot(columns, it.row, it.column) else null }
        val listState =
            remember(columns, largeTilesSpan, isLayoutModeEnabled, folders.map { it.enabled }) {
                EditTileListState(
                    gridTiles,
                    largeTiles,
                    columns = columns,
                    largeTilesSpan = largeTilesSpan,
                    hapticsViewModel = editModeHapticsViewModel.takeIf { isLayoutModeEnabled },
                    initialFolderSlots = editFolderSlots,
                    initialShapes = shapes,
                )
            }
        LaunchedEffect(listState, editFolderSlots) { listState.updateFolderSlots(editFolderSlots) }
        LaunchedEffect(listState, gridTiles, largeTiles, shapes) {
            listState.updateTiles(gridTiles, largeTiles, shapes)
        }

        // Until the user touches the media player tile, it is there and first,
        // so it takes the cells beside the first folder.
        // Reading the stored flag here, as the tiles may change while editing
        val keepMediaFirst = {
            if (!viewModel.shapesInteractor.isMediaTileTouched()) {
                val specs = currentTiles.map { it.tileSpec }
                val media = MediaPlayerTile.TILE
                if (media !in specs) {
                    onAddTile(media, 0)
                } else if (specs.first() != media) {
                    onSetTiles(listOf(media) + specs.filter { it != media })
                }
            }
        }
        LaunchedEffect(listState) { keepMediaFirst() }

        DefaultEditTileGrid(
            listState = listState,
            allTiles = tiles,
            modifier = modifier,
            scrollState = scrollState,
            snapshotViewModel = snapshotViewModel,
            onStopEditing = {
                keepMediaFirst()
                onStopEditing()
            },
            topBarActions = actions,
            useSingleLineTopBar = shadeModeInteractor.isDualShade,
            isLayoutModeEnabled = isLayoutModeEnabled,
            layoutTabViewModel = layoutTabViewModel,
            layoutTabComposer = viewModel.editModeLayoutTabComposer,
            editModeTabsComposer = viewModel.editModeTabsComposer,
            scrollbarModifierFactory = scrollbarModifierFactory,
            topBarModifier = topBarModifier,
            folders = editFolders,
            showFolderToggle = true,
        ) { action ->
            val currentSpecs = currentTiles.map { it.tileSpec }
            // Opening the dialog doesn't require a snapshot
            if (action != EditAction.ResetGrid) {
                snapshotViewModel.takeSnapshot(currentSpecs, largeTiles)
            }
            // Once the user does something with the media player tile, it is left where they put it
            val touchedSpec =
                when (action) {
                    is EditAction.RemoveTile -> action.tileSpec
                    is EditAction.InsertTile -> action.tileSpec
                    is EditAction.MoveToFolder -> action.tileSpec
                    is EditAction.SetTiles -> action.moved
                    is EditAction.SetMediaSize -> MediaPlayerTile.TILE
                    else -> null
                }
            if (touchedSpec != null && MediaPlayerTile.isMedia(touchedSpec)) {
                viewModel.shapesInteractor.setMediaTileTouched()
            }
            // Read the stored folders, as the ones in composition may lag behind quick changes
            val storedFolders = viewModel.folderInteractor.currentFolders()
            val anyFolderOn = storedFolders.any { it.enabled }

            // Stores the new folders, then orders the current tiles to match them
            fun commit(newFolders: List<QsFolderModel>, specs: List<TileSpec>) {
                viewModel.folderInteractor.setFolders(newFolders)
                onSetTiles(QsFolderModel.arrangeAll(newFolders, specs))
            }

            when (action) {
                is EditAction.AddTile -> {
                    onAddTile(action.tileSpec, listState.tileSpecs().size)
                }
                is EditAction.InsertTile -> {
                    if (anyFolderOn) {
                        val grid = listState.tileSpecs().toMutableList()
                        grid.remove(action.tileSpec)
                        grid.add(action.position.coerceIn(0, grid.size), action.tileSpec)
                        val newFolders = storedFolders.map { it.remove(listOf(action.tileSpec)) }
                        commit(
                            newFolders,
                            grid + newFolders.flatMap { it.tiles }.filter { it in currentSpecs },
                        )
                    } else {
                        onAddTile(action.tileSpec, action.position)
                    }
                }
                is EditAction.RemoveTile -> {
                    viewModel.folderInteractor.setFolders(
                        storedFolders.map { it.remove(listOf(action.tileSpec)) }
                    )
                    onRemoveTile(action.tileSpec)
                }
                is EditAction.MoveToFolder -> {
                    val specs = (currentSpecs + action.tileSpec).distinct()
                    // A tile is in one folder only: it leaves the other ones
                    val newFolders =
                        storedFolders.mapIndexed { index, folder ->
                            if (index == action.folder) {
                                folder.retain(specs).insert(action.tileSpec, action.index)
                            } else {
                                folder.retain(specs).remove(listOf(action.tileSpec))
                            }
                        }
                    if (action.tileSpec !in newFolders[action.folder].tiles) {
                        // The folder is full: put back a grid tile the drag had taken out
                        listState.updateTiles(gridTiles, largeTiles)
                    }
                    commit(newFolders, specs)
                }
                is EditAction.MoveFolder -> {
                    viewModel.folderInteractor.setFolderAt(
                        action.folder,
                        storedFolders[action.folder].copy(row = action.row, column = action.column),
                    )
                }
                is EditAction.SetFolderEnabled -> {
                    // A removed folder leaves its tiles at the end of the grid. A folder that is
                    // added goes to the last free place, below the others
                    val taken =
                        storedFolders
                            .filterIndexed { index, folder -> folder.enabled && index != action.folder }
                            .map { folderSlot(columns, it.row, it.column) }
                    val place =
                        if (action.folder == 0 && taken.isEmpty()) {
                            folderSlot(columns, 0, 0)
                        } else {
                            lastFreeFolderSlot(columns, taken)
                        }
                    if (!action.enabled) {
                        viewModel.folderInteractor.setFolderAt(action.folder, QsFolderModel())
                    } else if (place != null) {
                        viewModel.folderInteractor.setFolderAt(
                            action.folder,
                            QsFolderModel(enabled = true, row = place.row, column = place.column),
                        )
                    }
                }
                is EditAction.SetTiles -> {
                    if (anyFolderOn) {
                        // These are the tiles of the grid, so any of them has left its folder
                        val newFolders = storedFolders.map { it.remove(action.tileSpecs) }
                        commit(
                            newFolders,
                            action.tileSpecs +
                                newFolders.flatMap { it.tiles }.filter { it in currentSpecs },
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
                is EditAction.SetMediaSize -> {
                    val stored = viewModel.shapesInteractor.currentShapes()
                    viewModel.shapesInteractor.setShapes(
                        stored.withMediaWidth(action.width)
                    )
                }
                is EditAction.SetShape -> {
                    val stored = viewModel.shapesInteractor.currentShapes()
                    if (MediaPlayerTile.isMedia(action.tileSpec)) {
                        // Wider than 2 cells it is 1 cell high by itself (the shapes do that). At
                        // 2 cells wide, its height is 1 or 2. Growing past 4 cells wide goes back
                        // to 2, a smaller size by a handle goes one cell down
                        if (!action.isWide) {
                            viewModel.shapesInteractor.setShapes(
                                stored.withMediaHeight(if (action.isTall) 2 else 1)
                            )
                        } else {
                            val width =
                                when {
                                    !action.isLong -> stored.mediaWidth - 1
                                    stored.mediaWidth >= MEDIA_MAX_WIDTH -> MEDIA_MIN_WIDTH
                                    else -> stored.mediaWidth + 1
                                }
                            viewModel.shapesInteractor.setShapes(stored.withMediaWidth(width))
                        }
                    } else {
                        viewModel.shapesInteractor.setShapes(
                            stored.with(action.tileSpec, action.isTall, action.isLong)
                        )
                    }
                    if (
                        !SliderTiles.isSlider(action.tileSpec) &&
                            !MediaPlayerTile.isMedia(action.tileSpec)
                    ) {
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
