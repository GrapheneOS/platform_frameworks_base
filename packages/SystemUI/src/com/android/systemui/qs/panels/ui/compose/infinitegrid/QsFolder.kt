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

import android.content.Context
import android.ext.settings.ExtSettings
import android.provider.Settings
import android.service.quicksettings.Tile.STATE_INACTIVE
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.animation.Bounceable
import com.android.compose.animation.bounceable
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.Flags
import com.android.systemui.animation.Expandable
import com.android.systemui.animation.TransitionAnimator.Companion.dynamicTargetResolutionEnabled
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.flags.QsDetailedView
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.qs.panels.ui.compose.glassRim
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import com.android.systemui.qs.panels.ui.compose.qsRadius
import com.android.systemui.qs.panels.ui.compose.qsShadow
import com.android.systemui.qs.panels.ui.viewmodel.BounceableTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toIconProvider
import com.android.systemui.qs.panels.ui.viewmodel.toUiState
import com.android.systemui.qs.pipeline.shared.TileSpec

private val FolderCornerRadius = 28.dp
// Enough to keep the tiles in the corners clear of the rounded corners
private val FolderPadding = 10.dp
private val PlaceGap = 10.dp
private val CompactTileGap = 6.dp
internal val CompactIconSize = 18.dp
private const val INACTIVE_TILE_ALPHA = .12f
private const val EMPTY_SPOT_ALPHA = .05f

/** Whether the grid being composed is the first page, which is the one that holds the folder. */
val LocalIsFirstQsPage = compositionLocalOf { true }

/**
 * The shape of the folder, shared by quick settings and edit mode: one background with 2x2 places,
 * each split in 2x2 smaller spots once it holds more than one tile.
 *
 * @param placeSizes the number of tiles in each place
 * @param placeModifier applied to a place after its size is set
 * @param spot the content of a position of a place, given whether the place is split
 */
@Composable
fun FolderFrame(
    placeSizes: List<Int>,
    background: Color,
    modifier: Modifier = Modifier,
    placeModifier: (Int) -> Modifier = { Modifier },
    spot: @Composable (place: Int, position: Int, isSplit: Boolean) -> Unit,
) {
    Column(
        verticalArrangement = spacedBy(PlaceGap),
        modifier =
            modifier
                .qsShadow(RoundedCornerShape(qsRadius(FolderCornerRadius)))
                .clip(RoundedCornerShape(qsRadius(FolderCornerRadius)))
                .glassRim(RoundedCornerShape(qsRadius(FolderCornerRadius)))
                .background(background)
                .padding(FolderPadding),
    ) {
        for (placeRow in 0 until 2) {
            Row(
                horizontalArrangement = spacedBy(PlaceGap),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                for (placeColumn in 0 until 2) {
                    val place = placeRow * 2 + placeColumn
                    Box(Modifier.weight(1f).fillMaxSize().then(placeModifier(place))) {
                        if (placeSizes[place] <= 1) {
                            spot(place, 0, false)
                        } else {
                            SplitPlace(place, spot)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplitPlace(
    place: Int,
    spot: @Composable (place: Int, position: Int, isSplit: Boolean) -> Unit,
) {
    Column(verticalArrangement = spacedBy(CompactTileGap), modifier = Modifier.fillMaxSize()) {
        for (row in 0 until 2) {
            Row(
                horizontalArrangement = spacedBy(CompactTileGap),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                for (column in 0 until 2) {
                    Box(Modifier.weight(1f).fillMaxSize()) { spot(place, row * 2 + column, true) }
                }
            }
        }
    }
}

/** A place bounces with whichever of its tiles is bouncing. */
private class PlaceBounceable(private val tiles: List<Bounceable>) : Bounceable {
    override val bounce: Dp
        get() {
            var max = 0.dp
            tiles.forEach { if (it.bounce > max) max = it.bounce }
            return max
        }
}

/**
 * The Quick Settings folder. It is as tall as two rows of the grid. See [QsFolderModel] for how
 * tiles fill the places. Pressing a tile bounces it against its neighbors, as in the grid.
 */
@Composable
fun QsFolder(
    tiles: List<TileViewModel>,
    rowSpacing: Dp,
    squishiness: () -> Float,
    tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    detailsViewModel: DetailsViewModel?,
    requestToggleTextFeedback: (TileSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val panelStyle =
        rememberLiveSetting(Settings.Secure.QS_PANEL_STYLE) { ExtSettings.QS_PANEL_STYLE.get(it) }
    val places = QsFolderModel.places(tiles)
    val specs = tiles.map { it.spec }
    val bounceables = remember(specs) { List(specs.size) { BounceableTileViewModel() } }
    val placeBounceables =
        remember(bounceables) { QsFolderModel.places(bounceables).map { PlaceBounceable(it) } }
    val emptySpot = MaterialTheme.colorScheme.onSurface.copy(alpha = EMPTY_SPOT_ALPHA)

    FolderFrame(
        placeSizes = places.map { it.size },
        background = LocalAndroidColorScheme.current.surfaceEffect1.withPanelStyle(panelStyle),
        modifier = modifier.verticalSquish(squishiness).height(TileHeight * 2 + rowSpacing),
        placeModifier = { place ->
            val isStartColumn = place % 2 == 0
            Modifier.bounceable(
                bounceable = placeBounceables[place],
                previousBounceable = if (isStartColumn) null else placeBounceables[place - 1],
                nextBounceable = if (isStartColumn) placeBounceables[place + 1] else null,
                orientation = Orientation.Horizontal,
                bounceEnd = isStartColumn,
            )
        },
    ) { place, position, isSplit ->
        val tile = places[place].getOrNull(position)
        if (tile == null) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(percent = 50)).background(emptySpot))
        } else {
            val index = QsFolderModel.indexAt(place, position)
            // Only the two spots of a split row push each other, places are handled above
            val isStartColumn = position % 2 == 0
            val neighbor =
                if (isSplit) {
                    places[place]
                        .indices
                        .firstOrNull { it == (position xor 1) }
                        ?.let { bounceables[QsFolderModel.indexAt(place, it)] }
                } else {
                    null
                }
            key(tile.spec) {
                CompactTile(
                    tile = tile,
                    iconSize =
                        if (isSplit) CompactIconSize else CommonTileDefaults.SmallTileIconSize,
                    bounceable = bounceables[index],
                    previousBounceable = neighbor.takeIf { !isStartColumn },
                    nextBounceable = neighbor.takeIf { isStartColumn },
                    bounceEnd = isSplit && isStartColumn,
                    panelStyle = panelStyle,
                    tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                    detailsViewModel = detailsViewModel,
                    requestToggleTextFeedback = requestToggleTextFeedback,
                )
            }
        }
    }
}

/** An icon only tile of the folder. It clicks and long clicks like a small tile of the grid. */
@Composable
private fun CompactTile(
    tile: TileViewModel,
    iconSize: Dp,
    bounceable: Bounceable,
    previousBounceable: Bounceable?,
    nextBounceable: Bounceable?,
    bounceEnd: Boolean,
    panelStyle: Int,
    tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    detailsViewModel: DetailsViewModel?,
    requestToggleTextFeedback: (TileSpec) -> Unit,
) {
    LocalConfiguration.current
    val resources = LocalResources.current
    val uiState by
        produceState(tile.currentState.toUiState(resources), tile, resources) {
            tile.state.collect { value = it.toUiState(resources) }
        }
    val icon by
        produceState(tile.currentState.toIconProvider(), tile) {
            tile.state.collect { value = it.toIconProvider() }
        }
    val hapticsViewModel: TileHapticsViewModel =
        rememberViewModel(traceName = "TileHapticsViewModel") {
            tileHapticsViewModelFactory.create(tile)
        }

    val colors =
        TileDefaults.getColorForState(uiState, iconOnly = true)
            .sunnyFor(tile.spec, uiState)
    // The folder already has the inactive tile color, so inactive tiles need a tint to show
    val background =
        if (uiState.visualState == STATE_INACTIVE) {
            MaterialTheme.colorScheme.onSurface.copy(alpha = INACTIVE_TILE_ALPHA)
        } else {
            colors.background
        }
    val animatedColor by animateTileColorAsState(background, label = "QSFolderTileBackgroundColor")
    val shape by TileDefaults.animateTileShapeAsState(uiState)
    val expandable =
        if (dynamicTargetResolutionEnabled()) tile.expandable else remember { Expandable.empty() }
    val isClickable = uiState.handlesMainClick
    val isDualTarget = uiState.handlesToggleClick
    val interactionSource = remember { MutableInteractionSource() }

    Tooltip(
        text = uiState.label,
        modifier = Modifier.fillMaxSize(),
        enabled = Flags.enableQsTileTooltips(),
    ) { tooltipModifier ->
        TileExpandable(
            expandable = expandable,
            color = { animatedColor.withPanelStyle(panelStyle) },
            shape = shape,
            squishiness = { 1f },
            hapticsViewModel = hapticsViewModel,
            modifier =
                tooltipModifier
                    .fillMaxSize()
                    .bounceable(
                        bounceable = bounceable,
                        previousBounceable = previousBounceable,
                        nextBounceable = nextBounceable,
                        orientation = Orientation.Horizontal,
                        bounceEnd = bounceEnd,
                        interactionSource = interactionSource.takeIf { uiState.isToggleable },
                    ),
        ) { clickExpandable ->
            fun openDetails(): Boolean =
                QsDetailedView.isEnabled && detailsViewModel?.onTileClicked(tile.spec) == true

            // Same as a small tile: a long press opens the settings, unless a click toggles the
            // tile and a long press is the way to its details
            val useLongClickToSettings = !(isDualTarget && isClickable)
            val longClick: (() -> Unit)? =
                {
                        hapticsViewModel.setTileInteractionState(
                            TileHapticsViewModel.TileInteractionState.LONG_CLICKED
                        )
                        if (useLongClickToSettings) {
                            tile.settingsClick(clickExpandable)
                        } else if (!openDetails()) {
                            tile.mainClick(clickExpandable)
                        }
                    }
                    .takeIf { !useLongClickToSettings || uiState.handlesSettingsClick }

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.fillMaxSize()
                        .sunlight(tile.spec, uiState, colors)
                        .usbIndicator(tile.spec, iconOnly = true)
                        .tileCombinedClickable(
                            onClick = onClick@{
                                    if (!isClickable) return@onClick
                                    if (isDualTarget) {
                                        tile.toggleClick()
                                    } else {
                                        if (openDetails()) return@onClick
                                        tile.mainClick(clickExpandable)
                                    }
                                    hapticsViewModel.setTileInteractionState(
                                        TileHapticsViewModel.TileInteractionState.CLICKED
                                    )
                                    if (uiState.isToggleable) {
                                        requestToggleTextFeedback(tile.spec)
                                    }
                                },
                            onLongClick = longClick,
                            accessibilityUiState = uiState.accessibilityUiState,
                            interactionSource = interactionSource,
                            iconOnly = true,
                            isDualTarget = isDualTarget,
                            enabled = isClickable || longClick != null,
                        )
                        .tileTestTag(true),
            ) {
                val iconProvider: Context.() -> Icon = { getTileIcon(icon = icon) }
                SmallTileContent(
                    iconProvider = iconProvider,
                    color = colors.icon,
                    size = { iconSize },
                )
            }
        }
    }
}

/** "Panel style" (Graphium > Extra features): 1 translucent tiles, 2 outlined tiles. */
private fun Color.withPanelStyle(panelStyle: Int): Color =
    when (panelStyle) {
        1 -> copy(alpha = alpha * 0.45f)
        2 -> copy(alpha = alpha * 0.12f)
        else -> this
    }
