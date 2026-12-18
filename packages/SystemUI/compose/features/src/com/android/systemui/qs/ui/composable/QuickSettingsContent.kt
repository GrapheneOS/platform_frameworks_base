/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.qs.ui.composable

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.common.ui.composable.motionDriverOnCoordinates
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.headline.shared.StatusBarHeadline
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaPresentationStyle
import com.android.systemui.qs.composefragment.ui.GridAnchor
import com.android.systemui.qs.panels.shared.flags.QsLayoutMode
import com.android.systemui.qs.panels.shared.model.QsShadeComponent
import com.android.systemui.qs.panels.shared.model.QsShadeComponentOrdering
import com.android.systemui.qs.panels.ui.compose.TileGrid
import com.android.systemui.qs.panels.ui.viewmodel.QsShadeComponentsViewModel
import com.android.systemui.qs.shared.ui.QuickSettings.Elements
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R

@Composable
fun ContentScope.QuickSettingsContent(
    viewModel: QuickSettingsContainerViewModel,
    mediaInRow: Boolean,
    modifier: Modifier = Modifier,
    isTransitioningFromQuickSettingsToShade: () -> Boolean = { false },
    mediaSquishiness: () -> Float = { 1f },
    enableRevealEffect: Boolean = TileRevealFlag.isEnabledInSingleShade,
) {
    val contentScope = this
    // Create the QsShadeComponentsViewModel only if layout mode is enabled
    val shadeComponentsViewModel: QsShadeComponentsViewModel? =
        if (QsLayoutMode.isEnabled) {
            rememberViewModel("QuickSettingsContent") {
                viewModel.shadeComponentsViewModelFactory.create(isDualShade = false)
            }
        } else {
            null
        }

    QuickSettingsPanelLayout(
        // Brightness is a tile of the grid
        brightness = {},
        tiles =
            @Composable {
                var listening by remember { mutableStateOf(false) }
                LifecycleStartEffect(Unit) {
                    listening = true

                    onStopOrDispose { listening = false }
                }

                Box {
                    GridAnchor()
                    val revealModifier =
                        if (enableRevealEffect) {
                            val marginBottom =
                                with(LocalDensity.current) {
                                    QuickSettingsShade.Dimensions.VerticalPadding.toPx()
                                }

                            Modifier.motionDriverOnCoordinates("QSArea") {
                                val scrimOffset =
                                    viewModel.scrimViewModel.scrimOffset(it)?.y
                                        ?: return@motionDriverOnCoordinates it.findRootCoordinates()
                                            .size
                                            .height
                                            .toFloat()

                                scrimOffset - marginBottom
                            }
                        } else {
                            Modifier
                        }

                    TileGrid(
                        viewModel.tileGridViewModel,
                        listening = { listening },
                        modifier =
                            Modifier.element(Elements.QuickSettingsTiles).then(revealModifier),
                        enableRevealEffect = enableRevealEffect,
                    )
                }
            },
        media =
            @Composable {
                val qsMediaStyle =
                    com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQsMediaStyle()
                val qsMediaPresentation =
                    if (qsMediaStyle == com.android.systemui.qs.QsMediaPlacement.COMPACT) {
                        MediaPresentationStyle.Compact
                    } else {
                        MediaPresentationStyle.Default
                    }
                if (qsMediaStyle != com.android.systemui.qs.QsMediaPlacement.COMPACT) {
                    // Hidden in the settings: the player is in the Dynamic Island
                } else if (isAlwaysComposedContentVisible()) {
                    val currentIsTransitioningFromQuickSettingsToShade by
                        rememberUpdatedState(isTransitioningFromQuickSettingsToShade)
                    if (StatusBarHeadline.isEnabled) {
                        contentScope.Media(
                            viewModelFactory = viewModel.mediaViewModelFactory,
                            presentationStyle = qsMediaPresentation,
                            behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                            onDismissed = viewModel::onMediaSwipeToDismiss,
                            mediaSquishiness = mediaSquishiness,
                            location = Media.Location.QS,
                            canShowMediaSettings = {
                                !QuickSettingsContainerViewModel.mediaUiBehavior
                                    .isCarouselDismissible &&
                                    !currentIsTransitioningFromQuickSettingsToShade()
                            },
                        )
                    } else { // StatusBarHeadline.isEnabled is false
                        Element(key = Media.Elements.MediaCarousel, modifier = Modifier) {
                            contentScope.Media(
                                viewModelFactory = viewModel.mediaViewModelFactory,
                                presentationStyle = qsMediaPresentation,
                                behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                                onDismissed = viewModel::onMediaSwipeToDismiss,
                                mediaSquishiness = mediaSquishiness,
                                location = Media.Location.QS,
                                canShowMediaSettings = {
                                    !QuickSettingsContainerViewModel.mediaUiBehavior
                                        .isCarouselDismissible &&
                                        !currentIsTransitioningFromQuickSettingsToShade()
                                },
                            )
                        }
                    }
                } else {
                    // Add an empty box when QS content is not visible to keep the same number of
                    // elements.
                    Box(modifier = Modifier)
                }
            },
        ordering = shadeComponentsViewModel?.qsShadeComponents,
        mediaInRow = mediaInRow,
        showMedia = viewModel.showMedia,
        modifier =
            modifier
                .element(Elements.QuickSettingsContent)
                .padding(horizontal = dimensionResource(id = R.dimen.qs_horizontal_margin))
                .sysuiResTag("quick_settings_panel"),
    )
}

@Composable
private fun QuickSettingsPanelLayout(
    brightness: @Composable ColumnScope.() -> Unit,
    tiles: @Composable ColumnScope.() -> Unit,
    media: @Composable ColumnScope.() -> Unit,
    ordering: QsShadeComponentOrdering?,
    mediaInRow: Boolean,
    showMedia: Boolean,
    modifier: Modifier = Modifier,
) {
    if (mediaInRow) {
        Column(
            verticalArrangement = spacedBy(QuickSettingsShade.Dimensions.VerticalPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier,
        ) {
            brightness()
            Row(
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) { tiles() }
                Column(modifier = Modifier.weight(1f)) { media() }
            }
        }
    } else {
        // ordering is null if layout mode is off
        if (ordering != null) {
            OrderedQuickSettingsLayoutContent(
                ordering = ordering,
                showMedia = showMedia,
                media = media,
                sliders = brightness,
                tiles = tiles,
                modifier = modifier,
            )
        } else {
            Column(
                verticalArrangement = spacedBy(QuickSettingsShade.Dimensions.VerticalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = modifier,
            ) {
                brightness()
                tiles()
                if (showMedia) {
                    media()
                }
            }
        }
    }
}

@Composable
fun OrderedQuickSettingsLayoutContent(
    ordering: QsShadeComponentOrdering,
    showMedia: Boolean,
    media: @Composable ColumnScope.() -> Unit,
    sliders: @Composable ColumnScope.() -> Unit,
    tiles: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    footerBar: (@Composable ColumnScope.() -> Unit)? = null,
    bottomContentPadding: Dp? = null,
) {
    val elements = ordering.elements

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        val lastVisibleIndex = elements.indexOfLast { it.isVisible(showMedia) }

        elements.forEachIndexed { index, component ->
            // Include padding under the component if it's visible AND has any visible components
            // following it
            val includeBottomPadding = index < lastVisibleIndex && component.isVisible(showMedia)
            if (component.isVisible(showMedia)) {
                key(component) {
                    when (component) {
                        QsShadeComponent.MEDIA -> media()
                        QsShadeComponent.BRIGHTNESS -> sliders()
                        QsShadeComponent.TILES_GRID -> tiles()
                    }

                    if (includeBottomPadding) {
                        VerticalSeparator(QuickSettingsShade.Dimensions.VerticalPadding)
                    }
                }
            }
        }

        if (footerBar != null) {
            footerBar()
        }

        if (bottomContentPadding != null) {
            VerticalSeparator(bottomContentPadding)
        }
    }
}

private fun QsShadeComponent.isVisible(showMedia: Boolean): Boolean {
    // Brightness is a tile of the grid, so its own section takes no room
    return when (this) {
        QsShadeComponent.MEDIA -> showMedia
        QsShadeComponent.BRIGHTNESS -> false
        QsShadeComponent.TILES_GRID -> true
    }
}

@Composable
fun VerticalSeparator(height: Dp) {
    Spacer(Modifier.height(height = height).fillMaxWidth())
}
