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

@file:OptIn(ExperimentalFoundationApi::class)

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.clipScrollableContainer
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastMap
import androidx.compose.ui.zIndex
import com.android.compose.gesture.effect.rememberOffsetOverscrollEffectFactory
import com.android.compose.lifecycle.LaunchedEffectWithLifecycle
import com.android.compose.modifiers.height
import com.android.compose.modifiers.noOpScrollable
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.brightness.ui.compose.BrightnessSliderContent
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.load
import com.android.systemui.common.ui.icons.Undo
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.qs.panels.shared.flags.QsImmediateMouseDrag
import com.android.systemui.qs.panels.shared.flags.QsLayoutMode
import com.android.systemui.qs.panels.shared.model.MAX_FOLDERS
import com.android.systemui.qs.panels.shared.model.lastFreeFolderSlot
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.shared.model.MEDIA_MAX_WIDTH
import com.android.systemui.qs.panels.shared.model.MEDIA_MIN_WIDTH
import com.android.systemui.qs.panels.shared.model.MediaPlayerTile
import com.android.systemui.qs.panels.shared.model.SliderTiles
import com.android.systemui.qs.panels.ui.compose.DragAndDropState
import com.android.systemui.qs.panels.ui.compose.DragType
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.EditTileListState.Companion.INVALID_INDEX
import com.android.systemui.qs.panels.ui.compose.dragAndDropRemoveZone
import com.android.systemui.qs.panels.ui.compose.dragAndDropTileList
import com.android.systemui.qs.panels.ui.compose.dragAndDropTileSource
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.InactiveTileCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileArrangementPadding
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.ToggleTargetSize
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeLayoutTabDefaults.Media
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeLayoutTabDefaults.TilesGrid
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AUTO_SCROLL_DISTANCE
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AUTO_SCROLL_SPEED
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AUTO_SELECT_DEBOUNCE_MILLIS
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AVAILABLE_TILES_GRID_ALPHA
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AvailableTilesGridMinHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.CurrentTilesGridPadding
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.GridBackgroundCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.TilePlacementSpec
import com.android.systemui.qs.panels.ui.compose.selection.InteractiveTileContainer
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.compose.selection.PlacementEvent
import com.android.systemui.qs.panels.ui.compose.selection.QSDragAnchorsData
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState.ResizeOperation
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState.ResizeOperation.FinalResizeOperation
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState.ResizeOperation.TemporaryResizeOperation
import com.android.systemui.qs.panels.ui.compose.selection.StaticTileBadge
import com.android.systemui.qs.panels.ui.compose.selection.TileState
import com.android.systemui.qs.panels.ui.compose.selection.rememberResizingState
import com.android.systemui.qs.panels.ui.compose.selection.rememberSelectionState
import com.android.systemui.qs.panels.ui.compose.selection.selectableTile
import com.android.systemui.qs.panels.ui.model.EditModeTab
import com.android.systemui.qs.panels.ui.model.GridCell
import com.android.systemui.qs.panels.ui.model.SpacerGridCell
import com.android.systemui.qs.panels.ui.model.TileGridCell
import com.android.systemui.qs.panels.ui.viewmodel.EditModeLayoutTabViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditModeTabsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModelConstants.APP_ICON_INLINE_CONTENT_ID
import com.android.systemui.qs.panels.ui.viewmodel.EditTopBarActionViewModel
import com.android.systemui.qs.panels.ui.viewmodel.InfiniteGridSnapshotViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.model.TileCategory
import com.android.systemui.qs.shared.model.groupAndSort
import com.android.systemui.res.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * What the selection holds while a folder is selected, so that the one remove button of the top bar
 * and the selection of the tiles work for folders too.
 */
private fun folderSelectionSpec(index: Int): TileSpec = TileSpec.create("qs_folder_$index")

/** The folder that [spec] stands for in the selection, or null for a tile. */
private fun folderIndexOf(spec: TileSpec): Int? =
    spec.spec.removePrefix("qs_folder_").toIntOrNull()?.takeIf { spec.spec.startsWith("qs_folder_") }

/** A folder in edit mode: whether it is on, and the tiles that are in it. */
class EditFolder(val enabled: Boolean, val tiles: List<EditTileViewModel>)

sealed interface EditAction {
    data class AddTile(val tileSpec: TileSpec) : EditAction

    data class InsertTile(val tileSpec: TileSpec, val position: Int) : EditAction

    data class RemoveTile(val tileSpec: TileSpec) : EditAction

    data class SetTiles(val tileSpecs: List<TileSpec>, val moved: TileSpec? = null) : EditAction

    data class ResizeTile(val tileSpec: TileSpec, val toIcon: Boolean) : EditAction

    data object ResetGrid : EditAction

    /** Moves or adds the tile to the slot [index] of the folder. */
    data class MoveToFolder(val tileSpec: TileSpec, val index: Int, val folder: Int = 0) :
        EditAction

    /** Moves the folder so that its top start corner is at this grid cell. */
    data class MoveFolder(val row: Int, val column: Int, val folder: Int = 0) : EditAction

    data class SetFolderEnabled(val enabled: Boolean, val folder: Int = 0) : EditAction

    /** Sets the size of the media player: [width] 2 to 4 cells, [height] 1 or 2. */
    data class SetMediaSize(val width: Int, val height: Int) : EditAction

    /** Changes how a tile grows: [isWide] in width, or [isTall] in height. */
    data class SetShape(
        val tileSpec: TileSpec,
        val isWide: Boolean,
        val isTall: Boolean,
        val isLong: Boolean,
    ) : EditAction
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun DefaultEditTileGrid(
    listState: EditTileListState,
    allTiles: List<EditTileViewModel>,
    snapshotViewModel: InfiniteGridSnapshotViewModel,
    topBarActions: SnapshotStateList<EditTopBarActionViewModel>,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    onStopEditing: () -> Unit = {},
    useSingleLineTopBar: Boolean,
    isLayoutModeEnabled: Boolean = QsLayoutMode.isEnabled,
    layoutTabViewModel: EditModeLayoutTabViewModel,
    layoutTabComposer: EditModeLayoutTab,
    editModeTabsComposer: EditModeTabs,
    scrollbarModifierFactory: (@Composable (ScrollState) -> Modifier)? = null,
    topBarModifier: Modifier = Modifier,
    folders: List<EditFolder> = emptyList(),
    showFolderToggle: Boolean = false,
    onEditAction: (EditAction) -> Unit = {},
) {
    // tabsViewModel is null only if the QSLayoutMode flag is off or disabled
    val tabsViewModel: EditModeTabsViewModel? =
        if (isLayoutModeEnabled) {
            remember { EditModeTabsViewModel() }
        } else {
            null
        }
    val selectionState = rememberSelectionState()

    val folderSpecs = folders.flatMap { folder -> folder.tiles.map { it.tileSpec } }
    val currentFolders by rememberUpdatedState(folders)

    AutoSelectTiles(
        listState,
        folderSpecs + folders.indices.filter { folders[it].enabled }.map(::folderSelectionSpec),
        selectionState,
    )

    LaunchedEffect(selectionState.placementEvent) {
        selectionState.placementEvent?.let { event ->
            // Placing a tile on one in the folder moves it into the folder
            if (event is PlacementEvent.PlaceToTileSpec) {
                currentFolders.forEachIndexed { folderIndex, folder ->
                    val slot = folder.tiles.indexOfFirst { it.tileSpec == event.targetSpec }
                    if (slot != -1) {
                        onEditAction(EditAction.MoveToFolder(event.movingSpec, slot, folderIndex))
                        return@let
                    }
                }
            }
            listState
                .targetIndexForPlacement(event)
                .takeIf { it != INVALID_INDEX }
                ?.let { onEditAction(EditAction.InsertTile(event.movingSpec, it)) }
        }
    }

    // Undo is only available for the Edit tab
    val canUndo = tabsViewModel?.selectedTab?.isUndoAllowed != false && snapshotViewModel.canUndo
    val undoAction: @Composable RowScope.() -> Unit = {
        AnimatedVisibility(canUndo, enter = fadeIn(), exit = fadeOut()) {
            IconButton(
                enabled = canUndo,
                onClick = snapshotViewModel::undo.takeIf { canUndo } ?: {},
                colors =
                    IconButtonDefaults.iconButtonColors(
                        containerColor = LocalAndroidColorScheme.current.surfaceEffect1,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
            ) {
                Icon(
                    Undo,
                    contentDescription = stringResource(id = com.android.internal.R.string.undo),
                )
            }
        }
    }

    val scrollBehavior =
        if (useSingleLineTopBar) {
            TopAppBarDefaults.pinnedScrollBehavior()
        } else {
            TopAppBarDefaults.enterAlwaysScrollBehavior()
        }
    // Using current and available tiles to avoid the remove button's state rapidly toggling off and
    // on when adding a new tile
    val isTileRemovable: (TileSpec) -> Boolean by rememberUpdatedState { spec ->
        // A folder that is selected is removed with the same button
        folderIndexOf(spec) != null || allTiles.find { it.tileSpec == spec }?.isRemovable ?: false
    }
    val scaffold: @Composable (modifier: Modifier) -> Unit = { modifier ->
        Scaffold(
            modifier =
                modifier
                    .consumeWindowInsets(WindowInsets.displayCutout)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .sysuiResTag(EDIT_MODE_ROOT_TEST_TAG),
            containerColor = Color.Transparent,
            topBar = {
                EditModeExpandableTopBar(
                    onStopEditing = onStopEditing,
                    useSingleLineTopBar = useSingleLineTopBar,
                    subtitle = { expanded: Boolean ->
                        if (expanded && !useSingleLineTopBar) {
                            TopBarSubtitle(
                                listState,
                                selectionState,
                                tabsViewModel,
                                layoutTabViewModel,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    modifier = Modifier.statusBarsPadding().then(topBarModifier),
                    scrollBehavior = scrollBehavior,
                    collapsibleActions = topBarActions,
                    actions = {
                        undoAction()

                        AnimatedVisibility(
                            tabsViewModel?.selectedTab?.isRemovalAllowed != false,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            RemoveButton(
                                enabled =
                                    selectionState.selection?.let { isTileRemovable(it) } ?: false
                            ) {
                                selectionState.selection?.let { currentSelection ->
                                    val folderIndex = folderIndexOf(currentSelection)
                                    if (folderIndex != null) {
                                        selectionState.unSelect()
                                        onEditAction(EditAction.SetFolderEnabled(false, folderIndex))
                                        return@let
                                    }
                                    // Auto-select an adjacent tile when removing the selection,
                                    // prioritizing the next tile and falling back to the
                                    // previous
                                    // tile
                                    listState
                                        .findNeighboringTile(currentSelection)
                                        ?.let(selectionState::select)
                                    onEditAction(EditAction.RemoveTile(currentSelection))
                                }
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            CompositionLocalProvider(
                LocalOverscrollFactory provides rememberOffsetOverscrollEffectFactory()
            ) {
                NavBarInsetScrollZone {
                    val editTab: @Composable ColumnScope.(innerPadding: PaddingValues) -> Unit =
                        { innerPadding ->
                            EditTab(
                                allTiles = allTiles,
                                listState = listState,
                                selectionState = selectionState,
                                onEditAction = onEditAction,
                                innerPadding = innerPadding,
                                scrollState = scrollState,
                                useSingleLineTopBar = useSingleLineTopBar,
                                folders = folders,
                                showFolderToggle = showFolderToggle,
                            )
                        }

                    if (tabsViewModel != null) {
                        EditTabsPager(
                            tabsComposer = editModeTabsComposer,
                            tabsViewModel = tabsViewModel,
                            innerPadding = innerPadding,
                        ) { tab ->
                            when (tab) {
                                is EditModeTab.EditingTab -> {
                                    EditModeScrollableColumn(
                                        scrollState = scrollState,
                                        listState = listState,
                                        selectionState = selectionState,
                                        onEditAction = onEditAction,
                                        clipViewport = true,
                                        scrollbarModifierFactory = scrollbarModifierFactory,
                                    ) {
                                        editTab(innerPadding)
                                    }
                                }

                                is EditModeTab.LayoutTab -> {
                                    layoutTabComposer.Content(
                                        viewmodel = layoutTabViewModel,
                                        brightness = { QsBrightness() },
                                        tilesGrid = { TilesGrid() },
                                        media = {
                                            Media(
                                                textColor = MaterialTheme.colorScheme.onSurface,
                                                backgroundColor =
                                                    LocalAndroidColorScheme.current.surfaceEffect0,
                                            )
                                        },
                                        modifier =
                                            Modifier.fillMaxSize()
                                                .sysuiResTag(EDIT_MODE_LAYOUT_TAB_ROOT_TAG),
                                    )
                                }
                            }
                        }
                    } else {
                        EditModeScrollableColumn(
                            listState = listState,
                            selectionState = selectionState,
                            innerPadding = innerPadding,
                            includeBottomWindowInsets = true,
                            scrollState = scrollState,
                            onEditAction = onEditAction,
                            scrollbarModifierFactory = scrollbarModifierFactory,
                        ) {
                            editTab(innerPadding)
                        }
                    }
                }
            }
        }
    }

    if (isLayoutModeEnabled) {
        // Wrap the scaffold in a box so that the drag shadow shows over the content
        Box(modifier) {
            scaffold(Modifier)

            // Compose the drag shadow out of the scaffold to avoid it being clipped when dragged
            // out of the column.
            if (tabsViewModel?.selectedTab == EditModeTab.LayoutTab) {
                layoutTabComposer.DragShadow(
                    layoutTabViewModel,
                    brightness = { QsBrightness() },
                    tilesGrid = { TilesGrid() },
                    media = { Media() },
                    modifier = Modifier,
                )
            }
        }
    } else {
        scaffold(modifier)
    }
}

@Composable
private fun EditTabsPager(
    tabsComposer: EditModeTabs,
    tabsViewModel: EditModeTabsViewModel,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable (EditModeTab) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = spacedBy(dimensionResource(id = R.dimen.qs_label_container_margin)),
        modifier =
            modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        val pagerState = rememberPagerState { EditModeTabsViewModel.Tabs.size }
        LaunchedEffectWithLifecycle(tabsViewModel.selectedTabIndex) {
            pagerState.animateScrollToPage(tabsViewModel.selectedTabIndex)
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { page ->
            val tab = EditModeTabsViewModel.Tabs.getOrNull(page) ?: EditModeTab.EditingTab
            // Because we are using beyondViewportPageCount to keep pages composed, we need to wrap
            // each page in a focus group and stop navigation from switching to an offscreen page.
            Box(
                Modifier.focusGroup().focusProperties {
                    onEnter = {
                        if (page != pagerState.currentPage) {
                            cancelFocusChange()
                        }
                    }
                }
            ) {
                content(tab)
            }
        }

        tabsComposer.Content(
            viewModel = tabsViewModel,
            colors = EditModeTabsDefaults.colors(),
            modifier = Modifier,
        )
    }
}

@Composable
private fun EditTab(
    allTiles: List<EditTileViewModel>,
    listState: EditTileListState,
    innerPadding: PaddingValues,
    scrollState: ScrollState,
    selectionState: MutableSelectionState,
    onEditAction: (EditAction) -> Unit,
    useSingleLineTopBar: Boolean,
    folders: List<EditFolder>,
    showFolderToggle: Boolean,
) {
    AutoScrollGrid(listState, scrollState, innerPadding)

    LaunchedEffect(listState.dragType) {
        // Only scroll to the top when adding a new tile, not when reordering existing ones.
        if (listState.dragInProgress && listState.dragType == DragType.Add) {
            scrollState.animateScrollTo(0)
        }
    }

    if (!useSingleLineTopBar) {
        Spacer(Modifier.height(16.dp).sysuiResTag("EditTabSpacer"))
    }

    if (showFolderToggle) {
        // Only an Add button: a folder is removed from the folder itself, once it is selected
        val canAdd = lastFreeFolderSlot(listState.columns, listState.folderSlots.filterNotNull()) != null
        val firstOff = folders.indexOfFirst { !it.enabled }
        if (firstOff != -1 && canAdd) {
            AddFolderButton(firstOff, onEditAction)
        }
    }

    CurrentTilesGrid(
        listState = listState,
        selectionState = selectionState,
        onEditAction = onEditAction,
        folders = folders,
    )

    // Only show available tiles when a drag or placement isn't in progress, OR the drag is within
    // the current tiles grid.
    AnimatedAvailableTilesGrid(
        allTiles = allTiles,
        listState = listState,
        selectionState = selectionState,
        onEditAction = onEditAction,
        canLayoutTile = true,
        showAvailableTiles =
            !(listState.dragInProgress || selectionState.placementEnabled) ||
                listState.dragType == DragType.Move,
    )
}

/** Adds a Quick Settings folder, at the last free place. */
@Composable
private fun AddFolderButton(index: Int, onEditAction: (EditAction) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextButton(
            onClick = { onEditAction(EditAction.SetFolderEnabled(true, index)) },
            colors =
                ButtonDefaults.textButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
        ) {
            Text(text = stringResource(R.string.qs_folder_add), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun EditModeScrollableColumn(
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    scrollState: ScrollState,
    onEditAction: (EditAction) -> Unit,
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues? = null,
    clipViewport: Boolean = false,
    includeBottomWindowInsets: Boolean = false,
    scrollbarModifierFactory: (@Composable (ScrollState) -> Modifier)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollbarModifier =
        if (scrollbarModifierFactory != null) {
            scrollbarModifierFactory(scrollState)
        } else {
            Modifier
        }

    Column(
        verticalArrangement = spacedBy(dimensionResource(id = R.dimen.qs_label_container_margin)),
        modifier =
            modifier
                .fillMaxSize()
                .thenIf(innerPadding != null) {
                    // Apply top padding before the scroll so the scrollable doesn't show under
                    // the top bar
                    Modifier.padding(top = innerPadding!!.calculateTopPadding())
                }
                .clipScrollableContainer(Orientation.Vertical)
                .then(scrollbarModifier)
                .thenIf(clipViewport) {
                    Modifier.clip(RoundedCornerShape(GridBackgroundCornerRadius))
                }
                .verticalScroll(scrollState)
                .dragAndDropRemoveZone(listState) { spec, removalEnabled ->
                    if (removalEnabled) {
                        // If removal is enabled, remove the tile
                        onEditAction(EditAction.RemoveTile(spec))
                    } else {
                        // Otherwise submit the new tile ordering
                        onEditAction(EditAction.SetTiles(listState.tileSpecs()))
                        selectionState.select(spec)
                    }
                },
    ) {
        content()

        if (includeBottomWindowInsets) {
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
        }
    }
}

@Composable
private fun NavBarInsetScrollZone(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth()) {
        content()

        // Adding a scrollable box the size of the navigation bar at the bottom of the screen and
        // with a higher zIndex than the scrollable list of tiles.
        // This box intercepts scroll gestures in the navigation bar area without consuming them to
        // allow STL to handle them.
        Box(
            Modifier.align(Alignment.BottomCenter)
                .zIndex(2f)
                .fillMaxWidth()
                .windowInsetsBottomHeight(WindowInsets.navigationBars)
                .noOpScrollable(orientation = Orientation.Vertical)
        )
    }
}

/**
 * Auto-selects the first tile when needed
 *
 * This automatically selects the first tile if there's no current selections OR the current
 * selection was removed from the grid.
 */
@Composable
private fun AutoSelectTiles(
    listState: EditTileListState,
    folderSpecs: List<TileSpec>,
    selectionState: MutableSelectionState,
) {
    val specs = listState.tileSpecs() + folderSpecs
    val selection = selectionState.selection

    LaunchedEffect(listState.dragInProgress, selection, specs) {
        // Avoid changing the selection while a drag is in progress
        if (listState.dragInProgress) return@LaunchedEffect

        // Select the first tile if:
        // - Nothing is selected
        // - The selection was removed
        val selectFirstTile = selection == null || selection !in specs

        if (selectFirstTile) {
            // Debounce specs updates
            // We're delaying for a short moment to make sure we're selecting the first tile when
            // the grid is idle, in case we received multiple updates in rapid succession.
            // This would ideally be tied to the animation speed for correctness.
            delay(AUTO_SELECT_DEBOUNCE_MILLIS)
            specs.firstOrNull()?.let { firstSpec -> selectionState.select(firstSpec) }
        }
    }
}

@Composable
private fun AutoScrollGrid(
    listState: EditTileListState,
    scrollState: ScrollState,
    padding: PaddingValues,
) {
    val density = LocalDensity.current
    val (top, bottom) =
        remember(density) {
            with(density) {
                padding.calculateTopPadding().roundToPx() to
                    padding.calculateBottomPadding().roundToPx()
            }
        }
    val scrollTarget by
        remember(listState, scrollState, top, bottom) {
            derivedStateOf {
                val position = listState.draggedPosition
                if (position.isSpecified) {
                    // Return the scroll target needed based on the position of the drag movement,
                    // or null if we don't need to scroll
                    val y = position.y.roundToInt()
                    when {
                        y < AUTO_SCROLL_DISTANCE + top -> 0
                        y > scrollState.viewportSize - bottom - AUTO_SCROLL_DISTANCE ->
                            scrollState.maxValue
                        else -> null
                    }
                } else {
                    null
                }
            }
        }
    LaunchedEffect(scrollTarget, listState.dragInProgress) {
        if (listState.dragInProgress) {
            scrollTarget?.let {
                // Change the duration of the animation based on the distance to maintain the
                // same scrolling speed
                val distance = abs(it - scrollState.value)
                scrollState.animateScrollTo(
                    it,
                    animationSpec =
                        tween(durationMillis = distance * AUTO_SCROLL_SPEED, easing = LinearEasing),
                )
            }
        }
    }
}

private enum class EditModeHeaderState {
    PlaceTile,
    PlaceComponent,
    Idle,
}

@Composable
private fun rememberEditModeState(
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    layoutTabViewModel: EditModeLayoutTabViewModel,
): State<EditModeHeaderState> {
    val editGridHeaderState = remember { mutableStateOf(EditModeHeaderState.Idle) }
    LaunchedEffect(
        listState.dragInProgress,
        selectionState.selected,
        selectionState.placementEnabled,
        layoutTabViewModel.selectedComponentForMove,
    ) {
        editGridHeaderState.value =
            when {
                selectionState.placementEnabled -> EditModeHeaderState.PlaceTile
                layoutTabViewModel.selectedComponentForMove != null ->
                    EditModeHeaderState.PlaceComponent
                else -> EditModeHeaderState.Idle
            }
    }

    return editGridHeaderState
}

@Composable
private fun TopBarSubtitle(
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    tabsViewModel: EditModeTabsViewModel?,
    layoutTabViewModel: EditModeLayoutTabViewModel,
    modifier: Modifier = Modifier,
) {
    val editGridHeaderState by rememberEditModeState(listState, selectionState, layoutTabViewModel)

    AnimatedContent(
        targetState = editGridHeaderState,
        label = "EditModeTopBarSubtitle",
        modifier = modifier,
    ) { state ->
        val text =
            when (state) {
                EditModeHeaderState.PlaceTile -> stringResource(id = R.string.tap_to_position_tile)
                EditModeHeaderState.PlaceComponent ->
                    stringResource(id = R.string.tap_to_position_component)
                EditModeHeaderState.Idle -> {
                    val resId =
                        tabsViewModel?.selectedTab?.headerResId
                            ?: R.string.select_to_rearrange_tiles
                    stringResource(id = resId)
                }
            }
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RemoveButton(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val enabledTransition = updateTransition(enabled, "QSEditModeRemoveButton")
    val backgroundColor by
        enabledTransition.animateColor(transitionSpec = { tween() }) {
            if (it) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = .1f)
            }
        }
    val contentColor by
        enabledTransition.animateColor(transitionSpec = { tween() }) {
            if (it) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
            }
        }

    val interactionSource = remember { MutableInteractionSource() }
    // Using a Box instead of a Button to animate the colors
    Box(
        modifier
            .clip(RoundedCornerShape(percent = 50))
            .drawBehind {
                drawRoundRect(
                    color = backgroundColor,
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(focusRingShape = RoundedCornerShape(percent = 50)),
                enabled = enabled,
                onClick = onClick,
            )
            .padding(10.dp)
            .semantics { role = Role.Button }
    ) {
        BasicText(
            text = stringResource(R.string.qs_customize_remove),
            color = { contentColor },
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** Where the cells of the current tiles grid are, to find the one under a dragged tile. */
private class GridGeometry {
    var cells: List<GridCell> = emptyList()
    var padding = 0
    var spacing = 0
    var cellWidth = 0
    var cellHeight = 0
    var width = 0
    var isRtl = false

    fun offsetOf(cell: GridCell): IntOffset =
        IntOffset(
            padding + cell.column * (cellWidth + spacing),
            padding + cell.row * (cellHeight + spacing),
        )

    fun sizeOf(cell: GridCell): IntSize {
        val columns = (cell as? TileGridCell)?.width ?: 1
        val rows = (cell as? TileGridCell)?.height ?: 1
        return IntSize(
            cellWidth * columns + spacing * (columns - 1),
            cellHeight * rows + spacing * (rows - 1),
        )
    }

    /** The index of the cell at [position], and whether a tile dropped there goes after it. */
    fun cellAt(position: Offset): Pair<Int, Boolean>? {
        if (cells.isEmpty()) return 0 to false
        // Cells are laid out from the start, so mirror the position in RTL
        val x = if (isRtl) width - position.x else position.x
        cells.forEachIndexed { index, cell ->
            val start = offsetOf(cell)
            val size = sizeOf(cell)
            if (
                x >= start.x &&
                    x < start.x + size.width &&
                    position.y >= start.y &&
                    position.y < start.y + size.height
            ) {
                val isAfter =
                    cell is TileGridCell &&
                        ((cell.width > 1 && x > start.x + size.width / 2) ||
                            (cell.height > 1 && position.y > start.y + size.height / 2))
                return index to isAfter
            }
        }
        return null
    }
}

@Composable
private fun CurrentTilesGrid(
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    onEditAction: (EditAction) -> Unit,
    folders: List<EditFolder>,
) {
    val currentListState by rememberUpdatedState(listState)
    val currentOnEditAction by rememberUpdatedState(onEditAction)
    val folderRows = listState.folderSlots.filterNotNull().maxOfOrNull { it.row + it.height } ?: 1
    val rows =
        maxOf(
            listState.tiles.maxOfOrNull { it.row + ((it as? TileGridCell)?.height ?: 1) } ?: 0,
            folderRows,
        )
    val totalHeight by
        animateDpAsState(
            gridHeight(rows, TileHeight, TileArrangementPadding, CurrentTilesGridPadding),
            label = "QSEditCurrentTilesGridHeight",
        )
    var gridContentOffset by remember { mutableStateOf(Offset(0f, 0f)) }
    val coroutineScope = rememberCoroutineScope()
    val geometry = remember { GridGeometry() }
    val folderStates = remember { List(MAX_FOLDERS) { FolderEditorState() } }
    folderStates.forEachIndexed { folderIndex, folderState ->
        folderState.onTileDropped = { spec, index ->
            currentOnEditAction(EditAction.MoveToFolder(spec, index, folderIndex))
            selectionState.select(spec)
        }
    }
    val folderTargets = remember(folderStates) { FolderDropTargets(folderStates) }
    val anyFolderEnabled = folders.any { it.enabled }

    val primaryColor = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier =
            Modifier.fillMaxWidth()
                .height { totalHeight.roundToPx() }
                .border(
                    width = 2.dp,
                    color = primaryColor,
                    shape = RoundedCornerShape(GridBackgroundCornerRadius),
                )
                // A tap that no tile took, outside of the folders too, clears the selection
                .pointerInput(Unit) { detectTapGestures(onTap = { selectionState.unSelect() }) }
                .dragAndDropTileList(
                    cellAt = geometry::cellAt,
                    contentOffset = { gridContentOffset },
                    dragAndDropState = listState,
                    folder = folderTargets.takeIf { anyFolderEnabled },
                ) { spec ->
                    currentOnEditAction(EditAction.SetTiles(currentListState.tileSpecs(), spec))
                    selectionState.select(spec)
                }
                .onGloballyPositioned { coordinates ->
                    gridContentOffset = coordinates.positionInRoot()
                }
                .drawBehind {
                    drawRoundRect(
                        primaryColor,
                        cornerRadius = CornerRadius(GridBackgroundCornerRadius.toPx()),
                        alpha = .15f,
                    )
                }
                .sysuiResTag(CURRENT_TILES_GRID_TEST_TAG)
                .semantics {
                    // Set this as a single row grid to announce positions as a list instead of a
                    // grid
                    collectionInfo =
                        CollectionInfo(rowCount = 1, columnCount = listState.tilesCount)
                }
    ) {
        val density = LocalDensity.current
        val columns = listState.columns
        geometry.cells = listState.tiles
        geometry.width = constraints.maxWidth
        geometry.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        with(density) {
            geometry.padding = CurrentTilesGridPadding.roundToPx()
            geometry.spacing = TileArrangementPadding.roundToPx()
            geometry.cellHeight = TileHeight.roundToPx()
        }
        geometry.cellWidth =
            (constraints.maxWidth - 2 * geometry.padding - geometry.spacing * (columns - 1)) /
                columns

        listState.tiles.forEachIndexed { index, cell ->
            val cellKey =
                if (cell is TileGridCell) cell.tile.tileSpec.spec
                else "spacer-${cell.row}-${cell.column}"
            key(cellKey) {
                val target = geometry.offsetOf(cell)
                val offset by
                    animateIntOffsetAsState(
                        target,
                        TilePlacementSpec,
                        label = "QSEditTilePlacement",
                    )
                val size = geometry.sizeOf(cell)
                val isSelected =
                    cell is TileGridCell && selectionState.selection == cell.tile.tileSpec
                Box(
                    Modifier.zIndex(if (isSelected) 2f else 1f)
                        .offset { offset }
                        .size(
                            with(density) { size.width.toDp() },
                            with(density) { size.height.toDp() },
                        )
                ) {
                    when (cell) {
                        is TileGridCell ->
                            if (listState.isMoving(cell.tile.tileSpec)) {
                                // If the tile is being moved, replace it with a visible spacer
                                SpacerGridCell(
                                    Modifier.background(
                                        color =
                                            MaterialTheme.colorScheme.secondary.copy(
                                                alpha = EditModeTileDefaults.PLACEHOLDER_ALPHA
                                            ),
                                        shape = RoundedCornerShape(InactiveTileCornerRadius),
                                    )
                                )
                            } else {
                                TileGridCell(
                                    cell = cell,
                                    index = index,
                                    widthPx = size.width,
                                    dragAndDropState = listState,
                                    selectionState = selectionState,
                                    onResize = { operation ->
                                        onResizeOperation(
                                            operation,
                                            currentListState,
                                            currentOnEditAction,
                                        )
                                    },
                                    onRemoveTile = {
                                        currentOnEditAction(EditAction.RemoveTile(it))
                                    },
                                    onSetShape = currentOnEditAction,
                                    coroutineScope = coroutineScope,
                                    largeTilesSpan = listState.largeTilesSpan,
                                    // A tap on the handle of the media player makes it wider, and
                                    // from 4 cells back to 2
                                    isLong =
                                        !MediaPlayerTile.isMedia(cell.tile.tileSpec) &&
                                            listState.shapes.isLong(cell.tile.tileSpec),
                                )
                            }
                        is SpacerGridCell -> {
                            val placeTileLabel =
                                stringResource(R.string.accessibility_qs_edit_place_tile_action)
                            SpacerGridCell(
                                Modifier.thenIf(selectionState.placementEnabled) {
                                    Modifier.clickable(
                                            interactionSource = null,
                                            indication = null,
                                            onClickLabel = placeTileLabel,
                                        ) {
                                            selectionState.onTap(index)
                                        }
                                        .semantics { contentDescription = placeTileLabel }
                                }
                            )
                        }
                    }
                }
            }
        }

        // While the media player is dragged, the place it would snap to is outlined at its full
        // size, 2x2 or 2x4, as it is for a folder
        val draggedMedia = listState.draggedCell?.tile?.tileSpec
        if (draggedMedia != null && MediaPlayerTile.isMedia(draggedMedia)) {
            listState.tiles
                .filterIsInstance<TileGridCell>()
                .firstOrNull { MediaPlayerTile.isMedia(it.tile.tileSpec) }
                ?.let { target ->
                    val offset = geometry.offsetOf(target)
                    val size = geometry.sizeOf(target)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.offset { offset }
                                .size(
                                    with(density) { size.width.toDp() },
                                    with(density) { size.height.toDp() },
                                )
                                .zIndex(2f)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = .3f),
                                    RoundedCornerShape(InactiveTileCornerRadius),
                                )
                                .border(
                                    2.dp,
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(InactiveTileCornerRadius),
                                ),
                    ) {
                        // Rows by columns
                        Text(
                            text = "${target.height}x${target.width}",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
        }

        folders.forEachIndexed { folderIndex, folder ->
            val folderSlot = listState.folderSlots.getOrNull(folderIndex)
            if (folder.enabled && folderSlot != null) {
                val span = folderSlot.width
                val width = geometry.cellWidth * span + geometry.spacing * (span - 1)
                val height = geometry.cellHeight * QsFolderRows + geometry.spacing
                key(folderIndex) {
                    QsFolderEditor(
                        folderIndex = folderIndex,
                        // The handles are there while this folder is the selection, and go when
                        // something else is selected, or a tap outside clears the selection
                        isSelected = selectionState.selection == folderSelectionSpec(folderIndex),
                        onSelect = { selectionState.select(folderSelectionSpec(folderIndex)) },
                        otherFolders =
                            listState.folderSlots.filterIndexed { other, _ -> other != folderIndex }
                                .filterNotNull(),
                        state = folderStates[folderIndex],
                        tiles = folder.tiles,
                        listState = listState,
                        selectionState = selectionState,
                        onEditAction = onEditAction,
                        modifier =
                            Modifier.size(
                                with(density) { width.toDp() },
                                with(density) { height.toDp() },
                            ),
                        slot = folderSlot,
                        columns = columns,
                        cellWidth = geometry.cellWidth,
                        cellHeight = geometry.cellHeight,
                        spacing = geometry.spacing,
                        padding = geometry.padding,
                        // The tiles make room while the folder is still held
                        onPreview = { listState.moveFolder(folderIndex, it) },
                    )
                }
            }
        }
    }
}

private fun onResizeOperation(
    operation: ResizeOperation,
    listState: EditTileListState,
    onEditAction: (EditAction) -> Unit,
) {
    // Sliders and the media player have their own handles
    if (SliderTiles.isSlider(operation.spec) || MediaPlayerTile.isMedia(operation.spec)) return

    when (operation) {
        is TemporaryResizeOperation -> listState.resizeTile(operation.spec, operation.toIcon)
        is FinalResizeOperation -> {
            // Commit the new size of the tile IF the size changed. Do this check before a snapshot
            // is taken to avoid saving an unnecessary snapshot
            val isIcon = operation.spec !in listState.largeTilesSpecs
            if (isIcon != operation.toIcon) {
                onEditAction(EditAction.ResizeTile(operation.spec, operation.toIcon))
            }
        }
    }
}

/** The edge of a tile a [ResizeHandle] is on. */
/**
 * The handle in the corner of the media player in edit mode. Dragging it changes the width and the
 * height at once, in whole cells: 1 or 2 high, 2 to 4 wide. A tap goes between 2x2 and 2x4.
 */
@Composable
private fun MediaSizeHandle(
    width: Int,
    height: Int,
    stepX: Float,
    stepY: Float,
    label: String,
    onPreview: (Int, Int) -> Unit,
    onCommit: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnPreview by rememberUpdatedState(onPreview)
    val currentOnCommit by rememberUpdatedState(onCommit)
    var drag by remember { mutableStateOf(Offset.Zero) }

    fun target(): Pair<Int, Int> {
        if (stepX <= 0f) return width to height
        // Dragged away by a cell it is 4 wide, dragged back by a cell it is 2 wide
        val cells = (if (isRtl) -drag.x else drag.x) / stepX
        val newWidth =
            when {
                cells >= 1f -> MEDIA_MAX_WIDTH
                cells <= -1f -> MEDIA_MIN_WIDTH
                else -> width
            }
        return newWidth to 2
    }

    // Rows by columns
    val sizes = listOf(2 to 2, 2 to 4)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(36.dp)
                .pointerInput(width, height, stepX, stepY, isRtl) {
                    detectDragGestures(
                        onDragStart = { drag = Offset.Zero },
                        onDragCancel = {
                            drag = Offset.Zero
                            currentOnPreview(width, height)
                        },
                        onDragEnd = {
                            val (w, h) = target()
                            drag = Offset.Zero
                            currentOnCommit(w, h)
                        },
                    ) { change, amount ->
                        change.consume()
                        drag += amount
                        val (w, h) = target()
                        currentOnPreview(w, h)
                    }
                }
                .clickable(onClickLabel = label) {
                    val next = sizes[(sizes.indexOf(height to width) + 1).mod(sizes.size)]
                    currentOnCommit(next.second, next.first)
                },
    ) {
        Box(
            Modifier.size(20.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
        ) {
            // The arrow that points away from the tile, towards both ways of growing
            Text(
                text = "\u2198",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

private enum class HandleEdge {
    Top,
    Bottom,
    Start,
    End,
}

/**
 * A handle on an edge of the selected tile. Dragging it away from the tile grows the tile, towards
 * it shrinks it.
 */
@Composable
private fun ResizeHandle(
    edge: HandleEdge,
    label: String,
    onResize: (grow: Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnResize by rememberUpdatedState(onResize)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(32.dp)
                .pointerInput(edge, isRtl) {
                    var total = 0f
                    detectDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            val threshold = 20.dp.toPx()
                            if (total > threshold) currentOnResize(true)
                            else if (total < -threshold) currentOnResize(false)
                        },
                    ) { change, amount ->
                        change.consume()
                        // Positive is away from the tile
                        total +=
                            when (edge) {
                                HandleEdge.Top -> -amount.y
                                HandleEdge.Bottom -> amount.y
                                HandleEdge.End -> if (isRtl) -amount.x else amount.x
                                HandleEdge.Start -> if (isRtl) amount.x else -amount.x
                            }
                    }
                }
                .clickable(onClickLabel = label, onClick = onClick),
    ) {
        val isFlat = edge == HandleEdge.Top || edge == HandleEdge.Bottom
        Box(
            Modifier.size(
                    width = if (isFlat) 24.dp else 8.dp,
                    height = if (isFlat) 8.dp else 24.dp,
                )
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
        )
    }
}

@Composable
private fun AnimatedAvailableTilesGrid(
    allTiles: List<EditTileViewModel>,
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    showAvailableTiles: Boolean,
    canLayoutTile: Boolean,
    onEditAction: (EditAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Sets a minimum height to be used when available tiles are hidden
    Box(
        Modifier.fillMaxWidth().requiredHeightIn(AvailableTilesGridMinHeight).animateContentSize()
    ) {
        AnimatedVisibility(visible = showAvailableTiles, enter = fadeIn(), exit = fadeOut()) {
            // Hide available tiles when dragging
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement =
                    spacedBy(dimensionResource(id = R.dimen.qs_label_container_margin)),
                modifier = modifier.fillMaxSize(),
            ) {
                AvailableTileGrid(
                    allTiles,
                    selectionState,
                    listState.columns,
                    canLayoutTile = canLayoutTile,
                    { onEditAction(EditAction.AddTile(it)) }, // Add to the end
                    listState,
                )

                TextButton(
                    onClick = { onEditAction(EditAction.ResetGrid) },
                    colors =
                        ButtonDefaults.textButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    modifier = Modifier.padding(vertical = 16.dp),
                ) {
                    Text(
                        text = stringResource(id = com.android.internal.R.string.reset),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun AvailableTileGrid(
    tiles: List<EditTileViewModel>,
    selectionState: MutableSelectionState,
    columns: Int,
    canLayoutTile: Boolean,
    onAddTile: (TileSpec) -> Unit,
    dragAndDropState: DragAndDropState,
) {
    // Group and sort to get the proper order tiles should be displayed in
    val groupedTileSpecs =
        remember(tiles.fastMap { it.category }, tiles.fastMap { it.label }) {
            groupAndSort(tiles).mapValues { tiles -> tiles.value.map { it.tileSpec } }
        }
    // Map of TileSpec to EditTileViewModel to use with the grouped tilespecs
    val viewModelsMap = remember(tiles) { tiles.associateBy { it.tileSpec } }

    // Available tiles
    Column(
        verticalArrangement = spacedBy(2.dp),
        horizontalAlignment = Alignment.Start,
        modifier =
            Modifier.fillMaxWidth().wrapContentHeight().sysuiResTag(AVAILABLE_TILES_GRID_TEST_TAG),
    ) {
        groupedTileSpecs.entries.forEachIndexed { index, (category, tileSpecs) ->
            key(category) {
                val shape =
                    when (index) {
                        0 ->
                            RoundedCornerShape(
                                topStart = GridBackgroundCornerRadius,
                                topEnd = GridBackgroundCornerRadius,
                            )
                        groupedTileSpecs.size - 1 ->
                            RoundedCornerShape(
                                bottomStart = GridBackgroundCornerRadius,
                                bottomEnd = GridBackgroundCornerRadius,
                            )
                        else -> RectangleShape
                    }
                Column(
                    verticalArrangement = spacedBy(16.dp),
                    modifier =
                        Modifier.background(
                                brush = SolidColor(MaterialTheme.colorScheme.surface),
                                shape = shape,
                                alpha = AVAILABLE_TILES_GRID_ALPHA,
                            )
                            .padding(16.dp),
                ) {
                    CategoryHeader(
                        category,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    )
                    tileSpecs.chunked(columns).forEach { row ->
                        Row(
                            horizontalArrangement = spacedBy(TileArrangementPadding),
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        ) {
                            for (tileSpec in row) {
                                val viewModel = viewModelsMap[tileSpec] ?: continue
                                key(tileSpec) {
                                    AvailableTileGridCell(
                                        cell = viewModel,
                                        dragAndDropState = dragAndDropState,
                                        selectionState = selectionState,
                                        canLayoutTile = canLayoutTile,
                                        onAddTile = onAddTile,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }

                            // Spacers for incomplete rows
                            repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

private fun gridHeight(rows: Int, tileHeight: Dp, tilePadding: Dp, gridPadding: Dp): Dp {
    return ((tileHeight + tilePadding) * rows) + gridPadding * 2
}

@Composable
private fun rememberTileState(
    tile: EditTileViewModel,
    selectionState: MutableSelectionState,
): State<TileState> {
    val tileState = remember { mutableStateOf(TileState.New) }

    LaunchedEffect(selectionState.selection, selectionState.placementEnabled) {
        tileState.value =
            selectionState.tileStateFor(tile.tileSpec, tileState.value, canShowRemovalBadge = false)
    }

    return tileState
}

@Composable
private fun TileGridCell(
    cell: TileGridCell,
    index: Int,
    widthPx: Int,
    dragAndDropState: DragAndDropState,
    selectionState: MutableSelectionState,
    onResize: (operation: ResizeOperation) -> Unit,
    onRemoveTile: (TileSpec) -> Unit,
    onSetShape: (EditAction) -> Unit,
    coroutineScope: CoroutineScope,
    largeTilesSpan: Int,
    isLong: Boolean,
    modifier: Modifier = Modifier,
) {
    val tileState by rememberTileState(cell.tile, selectionState)
    val resizingState = rememberResizingState(cell.tile.tileSpec, cell.isIcon)

    if (tileState == TileState.Selected) {
        // If the tile is selected, listen to new target values from the draggable anchor to toggle
        // the tile's size
        LaunchedEffect(resizingState) {
            snapshotFlow { resizingState.temporaryResizeOperation }
                .onEach { onResize(it) }
                .launchIn(this)
            snapshotFlow { resizingState.finalResizeOperation }
                .onEach { onResize(it) }
                .launchIn(this)
        }
    }

    val tilePadding = with(LocalDensity.current) { TileArrangementPadding.roundToPx() }
    var anchorsData: QSDragAnchorsData? by remember { mutableStateOf(null) }

    val scope = rememberCoroutineScope()
    LaunchedEffect(resizingState.isDragActive, anchorsData, scope) {
        anchorsData?.let {
            // Avoid changing anchors during drag gestures as this will snap the drag handle to the
            // closest anchor
            if (!resizingState.isDragActive) {
                resizingState.updateAnchors(it, largeTilesSpan, tilePadding)

                // Launching the animation in a separate scope to avoid cancelling ongoing
                // animations
                scope.launch { resizingState.updateCurrentValue(it.isIcon) }
            }
        }
    }

    // Sliders are resized with their own handles, so they have no anchors
    val isMedia = MediaPlayerTile.isMedia(cell.tile.tileSpec)
    var cellWidthPx by remember { mutableStateOf(0) }
    var mediaPreview by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Sliders and the media player have a handle for their width instead
    val isSlider = SliderTiles.isSlider(cell.tile.tileSpec) || isMedia
    LaunchedEffect(cell.width, widthPx, isSlider) {
        if (!isSlider) {
            anchorsData = QSDragAnchorsData(cell.width == 1, widthPx)
        }
    }

    val spec = cell.tile.tileSpec
    val isTall = cell.height > 1
    val isWide = !isTall && cell.width > 1
    fun setShape(wide: Boolean, tall: Boolean, long: Boolean) {
        onSetShape(EditAction.SetShape(spec, isWide = wide, isTall = tall, isLong = long))
    }
    // The handle on the bottom grows the height, the one on a slider's side its width
    val resizeHeight: (Boolean) -> Unit = { grow ->
        when {
            grow && !isTall -> setShape(wide = false, tall = true, long = false)
            grow && isSlider -> setShape(wide = false, tall = true, long = true)
            !grow && isTall && isLong -> setShape(wide = false, tall = true, long = false)
            !grow && isTall -> setShape(wide = false, tall = false, long = false)
        }
    }
    val toggleHeight = {
        when {
            !isTall -> setShape(wide = false, tall = true, long = false)
            isSlider && !isLong -> setShape(wide = false, tall = true, long = true)
            else -> setShape(wide = false, tall = false, long = false)
        }
    }
    val resizeWidth: (Boolean) -> Unit = { grow ->
        setShape(wide = true, tall = false, long = grow && !isTall)
    }
    val changeHeightLabel = stringResource(R.string.qs_tile_change_height)
    val changeWidthLabel = stringResource(R.string.qs_tile_change_width)

    val tileName = cell.tile.label.text
    val colors = EditModeTileDefaults.editTileColors()
    val increaseSizeLabel =
        stringResource(R.string.accessibility_qs_edit_increase_tile_size_action, tileName)
    val decreaseSizeLabel =
        stringResource(R.string.accessibility_qs_edit_decrease_tile_size_action, tileName)
    val enablePlacementModeLabel =
        stringResource(R.string.accessibility_qs_edit_enable_placement_mode)
    val disablePlacementModeLabel =
        stringResource(R.string.accessibility_qs_edit_disable_placement_mode)
    val decorationClickLabel =
        when (tileState) {
            TileState.Removable ->
                stringResource(id = R.string.accessibility_qs_edit_remove_tile_action)
            TileState.Selected -> if (cell.isIcon) increaseSizeLabel else decreaseSizeLabel
            TileState.New,
            TileState.None,
            TileState.Placeable,
            TileState.GreyedOut -> null
        }

    val removeTile = {
        selectionState.unSelect()
        onRemoveTile(cell.tile.tileSpec)
    }
    InteractiveTileContainer(
        tileState = tileState,
        resizingState = resizingState,
        canResizeByDrag = !isSlider,
        modifier =
            modifier
                .fillMaxSize()
                .onSizeChanged { cellWidthPx = it.width }
                .tileTestTag(cell.isIcon),
        onClick = {
            if (tileState == TileState.Removable) {
                removeTile()
            } else if (tileState == TileState.Selected) {
                if (isSlider) {
                    resizeWidth(!isLong)
                } else {
                    coroutineScope.launch { resizingState.toggleCurrentValue() }
                }
            }
        },
        contentDescription = decorationClickLabel,
    ) {
        // Rapidly composing elements with the draggable modifier can cause visual jank. This
        // usually happens when resizing a tile multiple times. We can fix this by applying the
        // draggable modifier after the first frame
        var isSelectable by remember { mutableStateOf(false) }
        LaunchedEffect(dragAndDropState.dragInProgress) {
            isSelectable = !dragAndDropState.dragInProgress
        }
        val interactionSource = remember { MutableInteractionSource() }
        val selectableModifier = Modifier.selectableTile(cell.tile.tileSpec, selectionState)
        val draggableModifier =
            Modifier.dragAndDropTileSource(
                // The height too: a drag of a 2 high tile is that big
                sizedTile = SizedTileImpl(cell.tile, cell.width, cell.height),
                dragAndDropState = dragAndDropState,
                dragType = DragType.Move,
                isImmediateMouseDragEnabled = QsImmediateMouseDrag.isEnabled,
            ) {
                selectionState.select(cell.tile.tileSpec)
            }

        val selectActionLabel = stringResource(R.string.accessibility_qs_edit_select)
        val unselectActionLabel = stringResource(R.string.accessibility_qs_edit_unselect)
        val placeTileLabel = stringResource(R.string.accessibility_qs_edit_place_tile_action)
        val containerAlpha by animateFloatAsState(if (tileState == TileState.GreyedOut) .4f else 1f)
        val sizeDescription =
            stringResource(
                if (cell.isIcon) {
                    R.string.accessibility_qs_edit_tile_size_small
                } else {
                    R.string.accessibility_qs_edit_tile_size_large
                }
            )
        Box(
            Modifier.fillMaxSize()
                .keyboardShortcuts(cell.tile.tileSpec, selectionState, interactionSource) {
                    onResize(FinalResizeOperation(cell.tile.tileSpec, !cell.isIcon))
                }
                .clearAndSetSemantics {
                    contentDescription =
                        if (cell.tile.appName != null) {
                            "${cell.tile.label.text}, ${cell.tile.appName.text}"
                        } else {
                            cell.tile.label.text
                        }
                    selected = tileState == TileState.Selected || tileState == TileState.Placeable
                    stateDescription = sizeDescription
                    collectionItemInfo =
                        CollectionItemInfo(
                            rowIndex = 1,
                            rowSpan = 1,
                            columnIndex = index,
                            columnSpan = 1,
                        )

                    if (isSelectable) {
                        val clickLabel =
                            when {
                                selectionState.placementEnabled &&
                                    tileState == TileState.Placeable -> disablePlacementModeLabel
                                selectionState.placementEnabled -> placeTileLabel
                                tileState == TileState.Selected -> null
                                else -> selectActionLabel
                            }
                        if (clickLabel != null) {
                            onClick(label = clickLabel) {
                                selectionState.onTap(cell.tile.tileSpec)
                                true
                            }
                        }

                        val actions = mutableListOf<CustomAccessibilityAction>()
                        actions.add(
                            CustomAccessibilityAction(changeHeightLabel) {
                                toggleHeight()
                                true
                            }
                        )

                        if (selectionState.placementEnabled) {
                            // Add both the disabling and placing actions
                            actions.add(
                                CustomAccessibilityAction(disablePlacementModeLabel) {
                                    selectionState.exitPlacementMode()
                                    true
                                }
                            )
                            actions.add(
                                CustomAccessibilityAction(placeTileLabel) {
                                    selectionState.placeTileAt(cell.tile.tileSpec)
                                    true
                                }
                            )
                        } else {
                            // Don't allow for resizing during placement mode
                            val resizeActionLabel =
                                if (cell.isIcon) {
                                    increaseSizeLabel
                                } else {
                                    decreaseSizeLabel
                                }
                            actions.add(
                                CustomAccessibilityAction(resizeActionLabel) {
                                    onResize(FinalResizeOperation(cell.tile.tileSpec, !cell.isIcon))
                                    true
                                }
                            )
                            actions.add(
                                CustomAccessibilityAction(enablePlacementModeLabel) {
                                    selectionState.enterPlacementMode(cell.tile.tileSpec)
                                    true
                                }
                            )
                            if (tileState == TileState.Selected) {
                                actions.add(
                                    CustomAccessibilityAction(unselectActionLabel) {
                                        selectionState.unSelect()
                                        true
                                    }
                                )
                            } else {
                                actions.add(
                                    CustomAccessibilityAction(selectActionLabel) {
                                        selectionState.select(cell.tile.tileSpec)
                                        true
                                    }
                                )
                            }
                        }

                        customActions = actions
                    }
                }
                .indication(
                    interactionSource = interactionSource,
                    indication =
                        ripple(focusRingShape = RoundedCornerShape(InactiveTileCornerRadius)),
                )
                .thenIf(isSelectable) { draggableModifier }
                .tileBackground(
                    cornerRadius = InactiveTileCornerRadius,
                    alpha = { containerAlpha },
                    color = { colors.background },
                )
                .thenIf(isSelectable) { selectableModifier }
        ) {
            EditTile(tile = cell.tile, state = resizingState, progress = resizingState::progress)
        }

        if (tileState == TileState.Selected && isMedia) {
            // One handle, in the corner: it changes the width and the height at the same time.
            // The size it would snap to is outlined while it is dragged
            val density = LocalDensity.current
            val spacingPx = with(density) { TileArrangementPadding.toPx() }
            val stepX = if (cell.width > 0) (cellWidthPx + spacingPx) / cell.width else 0f
            val stepY = with(density) { (TileHeight + TileArrangementPadding).toPx() }
            mediaPreview?.let { (width, height) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.TopStart)
                            .requiredSize(
                                with(density) { (width * stepX - spacingPx).coerceAtLeast(1f).toDp() },
                                with(density) { (height * stepY - spacingPx).coerceAtLeast(1f).toDp() },
                            )
                            .zIndex(2f)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = .15f),
                                RoundedCornerShape(InactiveTileCornerRadius),
                            )
                            .border(
                                2.dp,
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(InactiveTileCornerRadius),
                            ),
                ) {
                    // Rows by columns: 2x2 or 2x4
                    Text(
                        text = "${height}x$width",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            MediaSizeHandle(
                width = cell.width,
                height = cell.height,
                stepX = stepX,
                stepY = stepY,
                label = changeWidthLabel,
                onPreview = { w, h ->
                    mediaPreview = if (w == cell.width && h == cell.height) null else w to h
                },
                onCommit = { w, h ->
                    mediaPreview = null
                    if (w != cell.width || h != cell.height) {
                        onSetShape(EditAction.SetMediaSize(w, h))
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).offset(12.dp, 12.dp).zIndex(3f),
            )
        } else if (tileState == TileState.Selected) {
            ResizeHandle(
                edge = HandleEdge.Top,
                label = changeHeightLabel,
                onResize = resizeHeight,
                onClick = toggleHeight,
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-12).dp).zIndex(3f),
            )
            ResizeHandle(
                edge = HandleEdge.Bottom,
                label = changeHeightLabel,
                onResize = resizeHeight,
                onClick = toggleHeight,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = 12.dp).zIndex(3f),
            )
            if (isSlider) {
                ResizeHandle(
                    edge = HandleEdge.End,
                    label = changeWidthLabel,
                    onResize = resizeWidth,
                    onClick = { resizeWidth(!isLong) },
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = 12.dp).zIndex(3f),
                )
            }
        }
    }
}

@Composable
private fun CategoryHeader(category: TileCategory, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(8.dp),
        modifier = modifier,
    ) {
        Icon(
            painter = painterResource(category.iconId),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = category.label.load() ?: "",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics(mergeDescendants = true) { heading() },
        )
    }
}

@Composable
private fun AvailableTileGridCell(
    cell: EditTileViewModel,
    dragAndDropState: DragAndDropState,
    selectionState: MutableSelectionState,
    canLayoutTile: Boolean,
    onAddTile: (TileSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stateDescription: String? =
        if (cell.isCurrent) {
            stringResource(R.string.accessibility_qs_edit_tile_already_added)
        } else {
            null
        }

    val alpha by animateFloatAsState(if (cell.isCurrent) .38f else 1f)
    val colors = EditModeTileDefaults.editTileColors()
    val onClick: () -> Unit = {
        onAddTile(cell.tileSpec)
        if (canLayoutTile) {
            selectionState.select(cell.tileSpec)
        }
    }
    val clickLabel =
        stringResource(id = R.string.accessibility_qs_edit_named_tile_add_action, cell.label.text)

    // Displays the tile as an icon tile with the label underneath
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = spacedBy(CommonTileDefaults.StartPadding, Alignment.Top),
        modifier =
            modifier
                .graphicsLayer { this.alpha = alpha }
                .semantics(mergeDescendants = true) {
                    contentDescription = cell.label.text
                    if (stateDescription != null) {
                        this.stateDescription = stateDescription
                    } else {
                        // This is needed due to b/418803616. When a clickable element that doesn't
                        // have semantics is slightly out of bounds of a scrollable container, it
                        // will be found by talkback. Because the text is off screen, it will say
                        // "Unlabelled". Instead, give it a role (that is also meaningful when on
                        // screen), and it will be skipped when not visible.
                        this.role = Role.Button
                        onClick(label = clickLabel) {
                            onClick()
                            true
                        }
                    }
                }
                .sysuiResTag(AVAILABLE_TILE_TEST_TAG),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .height(TileHeight)
                // Clear semantics here to prevent duplicate clickable bounds.
                // Both the inner icon Box and the StaticTileBadge have click modifiers
                // that generate their own clickable accessibility nodes. Since the parent
                // Column already handles the click action for the entire cell, clearing
                // the semantics on this wrapper Box hides both of those internal elements
                // from the accessibility tree, preventing a DuplicateClickableBoundsCheck failure.
                .clearAndSetSemantics {}
        ) {
            val interactionSource = remember { MutableInteractionSource() }
            val draggableModifier =
                if (cell.isCurrent || !canLayoutTile) {
                    Modifier
                } else {
                    Modifier.dragAndDropTileSource(
                        sizedTile =
                            // Available tiles are 1 wide, but the media player keeps its size
                            (dragAndDropState as? EditTileListState)
                                ?.takeIf { MediaPlayerTile.isMedia(cell.tileSpec) }
                                ?.let {
                                    val size = it.shapes.sizeOf(cell.tileSpec, false, it.largeTilesSpan)
                                    SizedTileImpl(cell, size.width, size.height)
                                } ?: SizedTileImpl(cell, 1),
                        dragAndDropState = dragAndDropState,
                        dragType = DragType.Add,
                        isImmediateMouseDragEnabled = QsImmediateMouseDrag.isEnabled,
                    ) {
                        selectionState.select(cell.tileSpec)
                    }
                }
            Box(
                Modifier.then(draggableModifier)
                    .fillMaxSize()
                    .tileBackground(cornerRadius = InactiveTileCornerRadius) { colors.background }
                    .indication(
                        interactionSource = interactionSource,
                        indication =
                            ripple(focusRingShape = RoundedCornerShape(InactiveTileCornerRadius)),
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = !cell.isCurrent,
                        onClick = onClick,
                        onClickLabel = clickLabel,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // Icon
                SmallTileContent(
                    iconProvider = { cell.icon },
                    color = colors.icon,
                    animateToEnd = true,
                )
            }

            StaticTileBadge(
                icon = Icons.Default.Add,
                contentDescription = clickLabel,
                enabled = !cell.isCurrent,
                onClick = onClick,
            )
        }
        // Clear semantics on text to avoid duplicated lines in Talkback since the parent column
        // holds the context description
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val inlinedLabel = cell.inlinedLabel
            val icon = cell.appIcon
            if (inlinedLabel != null && icon != null && icon is Icon.Loaded) {
                AppIconText(icon, inlinedLabel, colors.label)
            } else {
                Text(
                    cell.label.text,
                    maxLines = 2,
                    color = colors.label,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium.copy(hyphens = Hyphens.Auto),
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.AppIconText(
    icon: Icon.Loaded,
    label: AnnotatedString,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val iconSize: TextUnit = dimensionResource(R.dimen.qs_edit_mode_app_icon).value.sp
    val inlineContent =
        remember(icon) {
            mapOf(
                Pair(
                    APP_ICON_INLINE_CONTENT_ID,
                    InlineTextContent(
                        Placeholder(
                            width = iconSize,
                            height = iconSize,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                        )
                    ) {
                        Image(
                            rememberDrawablePainter(icon.drawable),
                            contentDescription = null,
                            Modifier.fillMaxSize(),
                        )
                    },
                )
            )
        }
    Text(
        label,
        maxLines = 2,
        color = color,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelMedium.copy(hyphens = Hyphens.Auto),
        inlineContent = inlineContent,
        modifier = modifier.align(Alignment.TopCenter),
    )
}

@Composable
private fun SpacerGridCell(modifier: Modifier = Modifier) {
    // By default, spacers are invisible and exist purely to catch drag movements
    Box(modifier.height(TileHeight).fillMaxWidth())
}

@Composable
fun EditTile(
    tile: EditTileViewModel,
    state: ResizingState,
    progress: () -> Float,
    colors: TileColors = EditModeTileDefaults.editTileColors(),
) {
    val defaultStartPadding = CommonTileDefaults.StartPadding
    val iconSizeDiff = CommonTileDefaults.SmallTileIconSize - CommonTileDefaults.LargeTileIconSize
    val toggleTargetSize = ToggleTargetSize
    Row(
        horizontalArrangement = spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.layout { measurable, constraints ->
                    val (min, max) = state.bounds
                    val currentProgress = progress()
                    // Always display the tile using the large size and trust the parent composable
                    // to clip the content as needed. This stop the labels from being truncated.
                    val width =
                        max?.roundToInt()?.takeIf { it > constraints.maxWidth }
                            ?: constraints.maxWidth
                    val placeable =
                        measurable.measure(constraints.copy(minWidth = width, maxWidth = width))

                    val startPadding =
                        if (currentProgress == 0f) {
                            // Find the center of the max width when the tile is icon only
                            iconHorizontalCenter(
                                padding = defaultStartPadding,
                                containerSize = constraints.maxWidth,
                                toggleTargetSize = toggleTargetSize,
                            )
                        } else {
                            // Find the center of the minimum width to hold the same position as the
                            // tile is resized.
                            val basePadding =
                                min?.let {
                                    iconHorizontalCenter(
                                        padding = defaultStartPadding,
                                        containerSize = it.roundToInt(),
                                        toggleTargetSize = toggleTargetSize,
                                    )
                                } ?: 0f
                            // Large tiles, represented with a progress of 1f, have a 0.dp padding
                            basePadding * (1f - currentProgress)
                        }

                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelative(
                            x = startPadding.roundToInt(),
                            y =
                                Alignment.CenterVertically.align(
                                    size = placeable.height,
                                    space = constraints.maxHeight,
                                ),
                        )
                    }
                }
                .largeTilePadding(),
    ) {
        // Icon
        Box(
            Modifier.size(ToggleTargetSize).thenIf(tile.isDualTarget) {
                Modifier.drawBehind { drawCircle(colors.iconBackground, alpha = progress()) }
            },
            contentAlignment = Alignment.Center,
        ) {
            SmallTileContent(
                iconProvider = { tile.icon },
                color = colors.icon,
                animateToEnd = true,
                size = { CommonTileDefaults.SmallTileIconSize - iconSizeDiff * progress() },
            )
        }

        // Labels, positioned after the icon
        LargeTileLabels(
            label = tile.label.text,
            secondaryLabel = tile.appName?.text,
            colors = colors,
            modifier = Modifier.weight(1f).graphicsLayer { this.alpha = progress() },
        )
    }
}

@VisibleForTesting
@Composable
fun QsBrightness(modifier: Modifier = Modifier) {
    BrightnessSliderContent(
        value = 50f,
        onValueChange = {},
        valueRange = 0f..100f,
        enabled = false,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun MeasureScope.iconHorizontalCenter(
    padding: Dp,
    containerSize: Int,
    toggleTargetSize: Dp,
): Float {
    return (containerSize - toggleTargetSize.roundToPx()) / 2f - padding.toPx()
}

private fun Modifier.tileBackground(
    cornerRadius: Dp,
    alpha: () -> Float = { 1f },
    color: () -> Color,
): Modifier {
    // Clip tile contents from overflowing past the tile
    return clip(RoundedCornerShape(cornerRadius)).drawBehind { drawRect(color(), alpha = alpha()) }
}

private fun Modifier.keyboardShortcuts(
    tileSpec: TileSpec,
    selectionState: MutableSelectionState,
    interactionSource: MutableInteractionSource,
    onResize: () -> Unit,
): Modifier {
    return focusable(interactionSource = interactionSource).onKeyEvent {
        if (it.type != KeyEventType.KeyUp) {
            false
        } else {
            when (it.key) {
                Key.Enter -> {
                    selectionState.onTap(tileSpec)
                    true
                }
                Key.M -> { // Move
                    selectionState.enterPlacementMode(tileSpec)
                    true
                }
                Key.R -> { // Resize
                    onResize()
                    true
                }
                else -> false
            }
        }
    }
}

private object EditModeTileDefaults {
    const val PLACEHOLDER_ALPHA = .3f
    const val AUTO_SCROLL_DISTANCE = 100
    const val AUTO_SCROLL_SPEED = 2 // 2ms per pixel
    const val AVAILABLE_TILES_GRID_ALPHA = .32f
    const val AUTO_SELECT_DEBOUNCE_MILLIS = 100L
    val CurrentTilesGridPadding = 10.dp
    val AvailableTilesGridMinHeight = 200.dp
    val GridBackgroundCornerRadius = 28.dp
    val TilePlacementSpec =
        spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioLowBouncy,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )

    @Composable
    fun editTileColors(): TileColors =
        TileColors(
            background = LocalAndroidColorScheme.current.surfaceEffect1,
            iconBackground = LocalAndroidColorScheme.current.surfaceEffect2,
            label = MaterialTheme.colorScheme.onSurface,
            secondaryLabel = MaterialTheme.colorScheme.onSurface,
            icon = MaterialTheme.colorScheme.onSurface,
        )
}

private const val QsFolderRows = 2
private const val EDIT_MODE_ROOT_TEST_TAG = "EditModeRoot"
private const val CURRENT_TILES_GRID_TEST_TAG = "CurrentTilesGrid"
private const val AVAILABLE_TILES_GRID_TEST_TAG = "AvailableTilesGrid"
private const val AVAILABLE_TILE_TEST_TAG = "AvailableTileTestTag"
private const val EDIT_MODE_LAYOUT_TAB_ROOT_TAG = "EditModeLayoutTabRoot"
