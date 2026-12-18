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

package com.android.systemui.qs.panels.ui.viewmodel

import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.lifecycle.ExclusiveActivatable
import com.android.systemui.lifecycle.Hydrator
import com.android.systemui.media.controls.ui.controller.MediaHierarchyManager.Companion.LOCATION_QS
import com.android.systemui.qs.panels.domain.interactor.QsFolderInteractor
import com.android.systemui.qs.panels.domain.interactor.QsShadeComponentsInteractor
import com.android.systemui.qs.panels.domain.interactor.TileShapesInteractor
import com.android.systemui.qs.panels.shared.model.MAX_FOLDERS
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.TileShapes
import com.android.systemui.qs.panels.shared.model.TileSize
import com.android.systemui.qs.panels.shared.model.folderSlots
import com.android.systemui.qs.panels.shared.model.packIntoPages
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeLayoutTab
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTabs
import com.android.systemui.qs.panels.ui.dialog.QSResetDialogDelegate
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class InfiniteGridViewModel
@AssistedInject
constructor(
    dynamicIconTilesViewModelFactory: DynamicIconTilesViewModel.Factory,
    val columnsWithMediaViewModelFactory: QSColumnsViewModel.Factory,
    val squishinessViewModel: TileSquishinessViewModel,
    val snapshotViewModelFactory: InfiniteGridSnapshotViewModel.Factory,
    val resetDialogDelegateFactory: QSResetDialogDelegate.Factory,
    val editTopBarActionsViewModelFactory: EditTopBarActionsViewModel.Factory,
    val editModeLayoutTabViewModelFactory: EditModeLayoutTabViewModel.Factory,
    val editModeLayoutTabComposer: EditModeLayoutTab,
    val editModeTabsComposer: EditModeTabs,
    qsShadeComponentsInteractor: QsShadeComponentsInteractor,
    val folderInteractor: QsFolderInteractor,
    val shapesInteractor: TileShapesInteractor,
    val brightnessSliderViewModelFactory: BrightnessSliderViewModel.Factory,
    val volumeSliderViewModelFactory: VolumeSliderViewModel.Factory,
) : ExclusiveActivatable(), PaginatableViewModel {
    private val hydrator = Hydrator("InfiniteGridViewModel.hydrator")

    val isLayoutModeEnabled: Boolean by
        hydrator.hydratedStateOf(
            initialValue = false,
            source = qsShadeComponentsInteractor.isLayoutModeEnabled,
        )

    /** The folders, [MAX_FOLDERS] places of which only the ones that are on are shown. */
    val folders: List<QsFolderModel> by hydrator.hydratedStateOf(source = folderInteractor.folders)

    val shapes: TileShapes by hydrator.hydratedStateOf(source = shapesInteractor.shapes)

    val iconTilesViewModel = dynamicIconTilesViewModelFactory.create()
    val columnsWithMediaViewModel =
        columnsWithMediaViewModelFactory.create(
            LOCATION_QS,
            QuickSettingsContainerViewModel.mediaUiBehavior,
        )

    override val pageKeys: Array<Any>
        get() =
            arrayOf(
                columnsWithMediaViewModel.columns,
                columnsWithMediaViewModel.largeSpan,
                iconTilesViewModel.largeTilesState.value,
                folders,
                shapes,
            )

    override fun splitIntoPages(tiles: List<TileViewModel>, rows: Int): List<List<TileViewModel>> {
        val columns = columnsWithMediaViewModel.columns
        val folderSpecs = folders.filter { it.enabled }.flatMap { it.tiles }.toSet()
        val (folderTiles, gridTiles) = tiles.partition { it.spec in folderSpecs }
        val pages =
            packIntoPages(
                gridTiles,
                sizeOf = { sizeOf(it.spec) },
                columns = columns,
                rows = rows,
                reserved = folderSlots(columns, folders),
            )
        // The first page also holds the tiles of the folder
        return if (folderTiles.isEmpty()) {
            pages
        } else {
            listOf(folderTiles + pages.firstOrNull().orEmpty()) + pages.drop(1)
        }
    }

    fun sizeOf(spec: TileSpec): TileSize =
        shapes.sizeOf(
            spec,
            isLarge = iconTilesViewModel.largeTilesState.value.contains(spec),
            largeSpan = columnsWithMediaViewModel.largeSpan,
        )

    override suspend fun onActivated(): Nothing {
        coroutineScope {
            launch { iconTilesViewModel.activate() }
            launch { columnsWithMediaViewModel.activate() }
            launch { hydrator.activate() }
            awaitCancellation()
        }
    }

    @AssistedFactory
    interface Factory : PaginatableViewModel.Factory {
        override fun create(): InfiniteGridViewModel
    }
}
