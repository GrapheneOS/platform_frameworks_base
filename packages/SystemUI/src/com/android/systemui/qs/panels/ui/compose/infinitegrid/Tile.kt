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

import android.content.Context
import android.content.res.Resources
import android.ext.settings.ExtSettings
import android.os.Trace
import android.provider.Settings
import android.service.quicksettings.Tile.STATE_ACTIVE
import android.service.quicksettings.Tile.STATE_INACTIVE
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.trace
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.compose.animation.Expandable
import com.android.compose.animation.bounceable
import com.android.compose.animation.rememberExpandableController
import com.android.compose.animation.scene.ContentScope
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.mechanics.compose.modifier.verticalFadeContentReveal
import com.android.mechanics.compose.modifier.verticalTactileSurfaceReveal
import com.android.mechanics.effects.VerticalTactileSurfaceRevealEffect
import com.android.systemui.Flags
import com.android.systemui.animation.Expandable
import com.android.systemui.animation.TransitionAnimator.Companion.dynamicTargetResolutionEnabled
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.gestures.handleMouseClick
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.flags.QsDetailedView
import com.android.systemui.qs.panels.ui.compose.BounceableInfo
import com.android.systemui.qs.panels.ui.compose.OnSunnyColor
import com.android.systemui.qs.panels.ui.compose.SunnyColor
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.qs.panels.ui.compose.glassRim
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.ActiveIconCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.ActiveTileCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.InactiveIconCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.InactiveTileCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.longPressLabelMoreDetails
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.longPressLabelSettings
import com.android.systemui.qs.panels.ui.compose.qsRadius
import com.android.systemui.qs.panels.ui.compose.qsShadow
import com.android.systemui.qs.panels.ui.viewmodel.AccessibilityUiState
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconProvider
import com.android.systemui.qs.panels.ui.viewmodel.TileUiState
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toIconProvider
import com.android.systemui.qs.panels.ui.viewmodel.toUiState
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.qs.tunable.qsTileRevealTunableAsState
import com.android.systemui.res.R
import kotlinx.coroutines.CoroutineScope
import platform.test.motion.compose.values.MotionTestValueKey
import platform.test.motion.compose.values.motionTestValues

private val TileViewModel.traceName
    get() = spec.toString().takeLast(Trace.MAX_SECTION_NAME_LEN)

/**
 * This composable function is responsible for rendering a tile based on the provided
 * [TileViewModel]. It handles different states of the tile (e.g., available, unavailable),
 * interactions (click, long click), and visual styles (icon only or large tile).
 *
 * @param tile The [TileViewModel] containing the data and logic for the tile.
 * @param iconOnly A boolean indicating whether to display only the icon of the tile or the full
 *   tile content (false for large tiles).
 * @param squishiness The float value representing the current squishiness factor of the tile, used
 *   for animations.
 * @param coroutineScope The [CoroutineScope] to launch coroutines for animations.
 * @param tileHapticsViewModelFactory A factory for creating a [TileHapticsViewModel] instance, used
 *   for haptic feedback.
 * @param modifier An optional [Modifier] to be applied to the root composable of the tile.
 * @param isVisible Whether the tile is currently visible. Defaults to true.
 * @param requestToggleTextFeedback A lambda function that is invoked when a toggleable icon only
 *   tile is clicked, used to request the feedback text.
 * @param detailsViewModel An optional [DetailsViewModel] used to handle navigation to a detailed
 *   view when a tile is clicked, if applicable.
 * @param enableRevealEffect If `true`, the tiles will animate using the reveal animation.
 */
@Composable
fun ContentScope.Tile(
    tile: TileViewModel,
    iconOnly: Boolean,
    squishiness: () -> Float,
    coroutineScope: CoroutineScope,
    bounceableInfo: BounceableInfo,
    tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    modifier: Modifier = Modifier,
    isVisible: () -> Boolean = { true },
    requestToggleTextFeedback: (TileSpec) -> Unit = {},
    detailsViewModel: DetailsViewModel?,
    enableRevealEffect: Boolean = false,
    height: Dp? = null,
    tall: Boolean = false,
) {
    trace(tile.traceName) {
        val currentBounceableInfo by rememberUpdatedState(bounceableInfo)
        val resources = resources()

        /*
         * Use produce state because [QSTile.State] doesn't have well defined equals (due to
         * inheritance). This way, even if tile.state changes, uiState may not change and lead to
         * recomposition.
         */
        val uiState by
            produceState(tile.currentState.toUiState(resources), tile, resources) {
                tile.state.collect { value = it.toUiState(resources) }
            }
        val isClickable = uiState.handlesMainClick

        val icon by
            produceState(tile.currentState.toIconProvider(), tile) {
                tile.state.collect { value = it.toIconProvider() }
            }

        val colors =
            TileDefaults.getColorForState(uiState, iconOnly)
                .sunnyFor(tile.spec, uiState)
                .lockdownFor(tile.spec, uiState, iconOnly)
        val hapticsViewModel: TileHapticsViewModel =
            rememberViewModel(traceName = "TileHapticsViewModel") {
                tileHapticsViewModelFactory.create(tile)
            }

        // TODO(b/361789146): Draw the shapes instead of clipping
        val tileShape by TileDefaults.animateTileShapeAsState(uiState)
        val animatedColor by
            animateTileColorAsState(colors.background, label = "QSTileBackgroundColor")
        // "Panel style" (Graphium > Extra features): 1 translucent tiles, 2 outlined tiles.
        val panelStyle =
            rememberLiveSetting(Settings.Secure.QS_PANEL_STYLE) {
                ExtSettings.QS_PANEL_STYLE.get(it)
            }
        val isDualTarget = uiState.handlesToggleClick
        val interactionSource = remember { MutableInteractionSource() }

        // Bounce the tile's container if it is toggleable and is not a large
        // dual target tile. These don't toggle on main click.
        val bounceContainer = uiState.isToggleable && (iconOnly || !isDualTarget)

        val surfaceRevealModifier: Modifier
        val contentRevealModifier: Modifier
        if (enableRevealEffect) {
            val animatedCornerRadius by animateTileDpAsState(TileDefaults.tileRadius(uiState))

            val tunable by qsTileRevealTunableAsState()
            surfaceRevealModifier =
                Modifier.verticalTactileSurfaceReveal(
                    effectSpec =
                        remember(tunable) {
                            VerticalTactileSurfaceRevealEffect(
                                maxCornerSize = { animatedCornerRadius },
                                guaranteeDistance = tunable.guaranteeDistanceDp.dp,
                                phase1HeightMin = tunable.phase1HeightMinDp.dp,
                                phase1MarginX = tunable.phase1MarginXDp.dp,
                                phase1FractionalInput = tunable.phase1FractionalInput,
                                phase2HeightPercentStart = tunable.phase2HeightPercentStart,
                                phase2FractionalInput = tunable.phase2FractionalInput,
                            )
                        },
                    label = tile.traceName,
                )

            contentRevealModifier = Modifier.verticalFadeContentReveal(label = tile.traceName)
        } else {
            surfaceRevealModifier = Modifier
            contentRevealModifier = Modifier
        }

        val expandable =
            if (dynamicTargetResolutionEnabled()) tile.expandable
            else remember { Expandable.empty() }
        Tooltip(
            text = uiState.label,
            modifier = modifier,
            enabled = Flags.enableQsTileTooltips(),
        ) { modifier ->
            TileExpandable(
                expandable = expandable,
                color = {
                    when (panelStyle) {
                        1 -> animatedColor.copy(alpha = animatedColor.alpha * 0.45f)
                        2 -> animatedColor.copy(alpha = animatedColor.alpha * 0.12f)
                        else -> animatedColor
                    }
                },
                shape = tileShape,
                squishiness = squishiness,
                hapticsViewModel = hapticsViewModel,
                modifier =
                    modifier
                        .then(surfaceRevealModifier)
                        .then(
                            if (panelStyle == 2) {
                                Modifier.border(
                                    androidx.compose.ui.unit.Dp(1.5f),
                                    colors.icon.copy(alpha = 0.6f),
                                    tileShape,
                                )
                            } else {
                                Modifier
                            }
                        )
                        .indication(
                            interactionSource = interactionSource,
                            indication =
                                ripple(
                                    focusRingShape = tileShape,
                                    enablePressIndication = false,
                                    enableHoverIndication = false,
                                    enableDragIndication = false,
                                ),
                        )
                        .sysuiResTag("tile_expandable")
                        .fillMaxWidth()
                        .bounceable(
                            currentBounceableInfo.bounceable,
                            currentBounceableInfo.previousTile,
                            currentBounceableInfo.nextTile,
                            orientation = Orientation.Horizontal,
                            bounceEnd = currentBounceableInfo.bounceEnd,
                            interactionSource = interactionSource.takeIf { bounceContainer },
                        ),
            ) { expandable ->
                // Use main click on long press for small, available dual target tiles.
                // Open settings otherwise.
                val useLongClickToSettings = !(iconOnly && isDualTarget && isClickable)
                val longClick: (() -> Unit)? =
                    {
                            hapticsViewModel.setTileInteractionState(
                                TileHapticsViewModel.TileInteractionState.LONG_CLICKED
                            )

                            if (useLongClickToSettings) {
                                tile.settingsClick(expandable)
                            } else {
                                val hasDetails =
                                    QsDetailedView.isEnabled &&
                                        detailsViewModel?.onTileClicked(tile.spec) == true
                                if (!hasDetails) {
                                    tile.mainClick(expandable)
                                }
                            }
                        }
                        .takeIf { !useLongClickToSettings || uiState.handlesSettingsClick }

                val isTileEnabled = isClickable || longClick != null
                TileContainer(
                    interactionSource = interactionSource,
                    onClick = onClick@{
                            if (!isClickable) return@onClick

                            if (iconOnly && isDualTarget) {
                                tile.toggleClick()
                            } else {
                                val hasDetails =
                                    QsDetailedView.isEnabled &&
                                        detailsViewModel?.onTileClicked(tile.spec) == true
                                if (hasDetails) return@onClick

                                // For those tile's who doesn't have a detailed view, process with
                                // their `onClick` behavior.
                                tile.mainClick(expandable)
                            }

                            // Side effects of the click
                            hapticsViewModel.setTileInteractionState(
                                TileHapticsViewModel.TileInteractionState.CLICKED
                            )

                            coroutineScope.launch {
                                // Bounce the content of the tile if we're not animating the
                                // container.
                                if (!bounceContainer) {
                                    currentBounceableInfo.bounceable.animateContentBounce(iconOnly)
                                }
                            }
                            if (uiState.isToggleable && iconOnly) {
                                // And show footer text feedback for icons
                                requestToggleTextFeedback(tile.spec)
                            }
                        },
                    onLongClick = longClick,
                    accessibilityUiState = uiState.accessibilityUiState,
                    iconOnly = iconOnly,
                    isDualTarget = isDualTarget,
                    enabled = isTileEnabled,
                    height = height ?: TileHeight,
                    modifier = Modifier.sunlight(tile.spec, uiState, colors).usbIndicator(tile.spec, iconOnly),
                ) {
                    val iconProvider: Context.() -> Icon = { getTileIcon(icon = icon) }
                    if (tall) {
                        // A tall tile: the icon with the label under it
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = spacedBy(8.dp),
                            modifier = contentRevealModifier.padding(horizontal = 4.dp),
                        ) {
                            SmallTileContent(iconProvider = iconProvider, color = colors.icon)
                            Text(
                                text = uiState.label,
                                color = colors.icon,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (iconOnly) {
                        SmallTileContent(
                            iconProvider = iconProvider,
                            color = colors.icon,
                            modifier =
                                contentRevealModifier.bounceScale {
                                    currentBounceableInfo.bounceable.iconBounceScale
                                },
                        )
                    } else {
                        val iconShape by TileDefaults.animateIconShapeAsState(uiState)
                        val secondaryClick: (() -> Unit)? =
                            {
                                    hapticsViewModel.setTileInteractionState(
                                        TileHapticsViewModel.TileInteractionState.CLICKED
                                    )
                                    tile.toggleClick()
                                }
                                .takeIf { isDualTarget }
                        LargeTileContent(
                            label = uiState.label,
                            secondaryLabel = uiState.secondaryLabel,
                            iconProvider = iconProvider,
                            sideDrawable = uiState.sideDrawable,
                            colors = colors,
                            iconShape = iconShape,
                            toggleClick = secondaryClick,
                            onLongClick = longClick,
                            accessibilityUiState = uiState.accessibilityUiState,
                            squishiness = squishiness,
                            isVisible = isVisible,
                            textScale = { currentBounceableInfo.bounceable.textBounceScale },
                            modifier =
                                contentRevealModifier
                                    .largeTilePadding(isDualTarget = uiState.handlesSettingsClick)
                                    .usbContentPadding(tile.spec),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TileExpandable(
    expandable: Expandable,
    color: () -> Color,
    shape: Shape,
    squishiness: () -> Float,
    hapticsViewModel: TileHapticsViewModel?,
    modifier: Modifier = Modifier,
    content: @Composable (Expandable) -> Unit,
) {
    Expandable(
        expandable = expandable,
        controller = rememberExpandableController(color = color, shape = shape),
        modifier =
            modifier
                .qsShadow(shape)
                .clip(shape)
                .glassRim(shape)
                .motionTestValues { squishiness() exportAs TileMotionTestKeys.Squishness }
                .verticalSquish(squishiness),
        useModifierBasedImplementation = true,
    ) {
        content(hapticsViewModel?.createStateAwareExpandable(it) ?: it)
    }
}

@Composable
fun TileContainer(
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    accessibilityUiState: AccessibilityUiState,
    iconOnly: Boolean,
    isDualTarget: Boolean,
    interactionSource: MutableInteractionSource?,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    enabled: Boolean = true,
    height: Dp = TileHeight,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier =
            modifier
                .height(height)
                .fillMaxWidth()
                .tileCombinedClickable(
                    onClick = onClick ?: {},
                    onLongClick = onLongClick,
                    accessibilityUiState = accessibilityUiState,
                    iconOnly = iconOnly,
                    isDualTarget = isDualTarget,
                    interactionSource = interactionSource,
                    enabled = enabled,
                )
                .tileTestTag(iconOnly),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun SmallStaticTile(
    uiState: TileUiState,
    iconProvider: IconProvider,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val colors = TileDefaults.getColorForState(uiState = uiState, iconOnly = true)

    Box(
        modifier
            .clip(TileDefaults.animateTileShapeAsState(uiState).value)
            .background(colors.background)
            .size(TileHeight)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SmallTileContent(
            iconProvider = { getTileIcon(icon = iconProvider) },
            color = colors.icon,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
fun LargeStaticTile(
    uiState: TileUiState,
    iconProvider: IconProvider,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val colors = TileDefaults.getColorForState(uiState = uiState, iconOnly = false)

    Box(
        modifier
            .clip(TileDefaults.animateTileShapeAsState(uiState).value)
            .background(colors.background)
            .height(TileHeight)
            .clickable(onClick = onClick)
            .largeTilePadding(),
        contentAlignment = Alignment.Center,
    ) {
        LargeTileContent(
            label = uiState.label,
            secondaryLabel = "",
            iconProvider = { getTileIcon(icon = iconProvider) },
            sideDrawable = null,
            colors = colors,
            squishiness = { 1f },
        )
    }
}

internal fun Context.getTileIcon(icon: IconProvider): Icon {
    return icon.icon?.let {
        if (it is QSTileImpl.ResourceIcon) {
            Icon.Resource(it.resId, null)
        } else {
            Icon.Loaded(it.getDrawable(this), null)
        }
    } ?: Icon.Resource(R.drawable.ic_error_outline, null)
}

fun tileHorizontalArrangement(): Arrangement.Horizontal {
    return spacedBy(space = CommonTileDefaults.TileArrangementPadding, alignment = Alignment.Start)
}

@Composable
fun Modifier.tileCombinedClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    accessibilityUiState: AccessibilityUiState,
    interactionSource: MutableInteractionSource?,
    iconOnly: Boolean,
    isDualTarget: Boolean,
    enabled: Boolean = true,
): Modifier {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentEnabled by rememberUpdatedState(enabled)
    val longPressLabel =
        if (iconOnly && isDualTarget) longPressLabelMoreDetails() else longPressLabelSettings()

    return this.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onClickLabel = accessibilityUiState.clickLabel,
            onLongClickLabel = longPressLabel,
            hapticFeedbackEnabled = false, // Haptics handled separately
            interactionSource = interactionSource,
            enabled = enabled,
        )
        .thenIf(Flags.qsInterceptMouseClicks()) {
            Modifier.pointerInput(Unit) {
                handleMouseClick(
                    onPrimaryClick = {
                        if (currentEnabled) {
                            currentOnClick()
                        }
                    },
                    onSecondaryClick = {
                        if (currentEnabled) {
                            currentOnLongClick?.invoke()
                        }
                    },
                )
            }
        }
        .semantics {
            val accessibilityRole =
                if (iconOnly && isDualTarget) {
                    Role.Switch
                } else {
                    accessibilityUiState.accessibilityRole
                }
            if (accessibilityRole == Role.Switch) {
                accessibilityUiState.toggleableState?.let { toggleableState = it }
            }
            role = accessibilityRole
            stateDescription = accessibilityUiState.stateDescription
        }
        .thenIf(iconOnly) {
            Modifier.semantics { contentDescription = accessibilityUiState.contentDescription }
        }
}

data class TileColors(
    val background: Color,
    val iconBackground: Color,
    val label: Color,
    val secondaryLabel: Color,
    val icon: Color,
)

@VisibleForTesting
object TileMotionTestKeys {
    val Squishness = MotionTestValueKey<Float>("tile_squishiness")
}

internal object TileDefaults {
    /** An active tile uses the active color as background */
    @Composable
    @ReadOnlyComposable
    fun activeTileColors(): TileColors =
        TileColors(
            background = MaterialTheme.colorScheme.primary,
            iconBackground = MaterialTheme.colorScheme.primary,
            label = MaterialTheme.colorScheme.onPrimary,
            secondaryLabel = MaterialTheme.colorScheme.onPrimary,
            icon = MaterialTheme.colorScheme.onPrimary,
        )

    /** An active tile with dual target only show the active color on the icon */
    @Composable
    @ReadOnlyComposable
    fun activeDualTargetTileColors(): TileColors =
        TileColors(
            background = LocalAndroidColorScheme.current.surfaceEffect1,
            iconBackground = MaterialTheme.colorScheme.primary,
            label = MaterialTheme.colorScheme.onSurface,
            secondaryLabel = MaterialTheme.colorScheme.onSurface,
            icon = MaterialTheme.colorScheme.onPrimary,
        )

    @Composable
    @ReadOnlyComposable
    fun inactiveDualTargetTileColors(): TileColors =
        TileColors(
            background = LocalAndroidColorScheme.current.surfaceEffect1,
            iconBackground = LocalAndroidColorScheme.current.surfaceEffect2,
            label = MaterialTheme.colorScheme.onSurface,
            secondaryLabel = MaterialTheme.colorScheme.onSurface,
            icon = MaterialTheme.colorScheme.onSurface,
        )

    @Composable
    @ReadOnlyComposable
    fun inactiveTileColors(): TileColors =
        TileColors(
            background = LocalAndroidColorScheme.current.surfaceEffect1,
            iconBackground = Color.Transparent,
            label = MaterialTheme.colorScheme.onSurface,
            secondaryLabel = MaterialTheme.colorScheme.onSurface,
            icon = MaterialTheme.colorScheme.onSurface,
        )

    @Composable
    @ReadOnlyComposable
    fun unavailableTileColors(): TileColors {
        val surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = .18f)
        val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)
        return TileColors(
            background = surfaceColor,
            iconBackground = surfaceColor,
            label = onSurfaceVariantColor,
            secondaryLabel = onSurfaceVariantColor,
            icon = onSurfaceVariantColor,
        )
    }

    @Composable
    @ReadOnlyComposable
    fun getColorForState(uiState: TileUiState, iconOnly: Boolean): TileColors {
        return when (uiState.visualState) {
            STATE_ACTIVE -> {
                if (uiState.handlesToggleClick && !iconOnly) {
                    activeDualTargetTileColors()
                } else {
                    activeTileColors()
                }
            }

            STATE_INACTIVE -> {
                if (uiState.handlesToggleClick && !iconOnly) {
                    inactiveDualTargetTileColors()
                } else {
                    inactiveTileColors()
                }
            }

            else -> unavailableTileColors()
        }
    }

    /**
     * The corner scale of the user's shape choice (Graphium > Extra features): 1 squarer, 2
     * rounder, anything else leaves the device's own corners.
     */
    @Composable
    private fun shapeScale(): Float {
        val shape =
            rememberLiveSetting(Settings.Secure.QS_TILE_SHAPE) { ExtSettings.QS_TILE_SHAPE.get(it) }
        return when (shape) {
            1 -> 0.3f
            2 -> 1.6f
            else -> 1f
        }
    }

    @Composable
    fun iconRadius(uiState: TileUiState): Dp {
        val radius =
            when (uiState.visualState) {
                STATE_ACTIVE -> ActiveIconCornerRadius
                STATE_INACTIVE -> InactiveIconCornerRadius
                else -> InactiveIconCornerRadius
            }
        return qsRadius(radius * shapeScale())
    }

    @Composable
    fun tileRadius(uiState: TileUiState): Dp {
        val radius =
            when (uiState.visualState) {
                STATE_ACTIVE -> ActiveTileCornerRadius
                STATE_INACTIVE -> InactiveTileCornerRadius
                else -> InactiveTileCornerRadius
            }
        return qsRadius(radius * shapeScale())
    }

    @Composable
    fun animateIconShapeAsState(uiState: TileUiState): State<RoundedCornerShape> {
        return animateShapeAsState(
            targetValue = iconRadius(uiState),
            label = "QSTileIconCornerRadius",
        )
    }

    @Composable
    fun animateTileShapeAsState(uiState: TileUiState): State<RoundedCornerShape> {
        return animateShapeAsState(targetValue = tileRadius(uiState), label = "QSTileCornerRadius")
    }

    @Composable
    fun animateShapeAsState(targetValue: Dp, label: String): State<RoundedCornerShape> {
        val animatedCornerRadius by animateTileDpAsState(targetValue = targetValue, label = label)

        return remember {
            val corner =
                object : CornerSize {
                    override fun toPx(shapeSize: Size, density: Density): Float {
                        return with(density) { animatedCornerRadius.toPx() }
                    }
                }
            mutableStateOf(RoundedCornerShape(corner))
        }
    }
}

/**
 * A composable function that returns the [Resources]. It will be recomposed when [Configuration]
 * gets updated.
 */
@Composable
@ReadOnlyComposable
private fun resources(): Resources {
    LocalConfiguration.current
    return LocalResources.current
}

/** Night Light warms the screen, so its icon is always sunny, and so is its fill when on. */
/**
 * The lockdown tile, like the modes tile: the whole tile is glass, and the icon is in its own
 * circle, which is a filled rounded square with a closed padlock while lockdown is on.
 */
@Composable
internal fun TileColors.lockdownFor(
    spec: TileSpec,
    uiState: TileUiState,
    iconOnly: Boolean,
): TileColors {
    if (spec.spec != LockdownSpec || iconOnly) return this
    return when (uiState.visualState) {
        STATE_ACTIVE -> TileDefaults.activeDualTargetTileColors()
        STATE_INACTIVE -> TileDefaults.inactiveDualTargetTileColors()
        else -> this
    }
}

internal fun TileColors.sunnyFor(spec: TileSpec, uiState: TileUiState): TileColors {
    if (spec.spec != NightLightSpec && spec.spec != FlashlightSpec) return this
    return when {
        uiState.visualState == STATE_INACTIVE ->
            if (spec.spec == NightLightSpec) copy(icon = SunnyColor) else this
        uiState.visualState != STATE_ACTIVE -> this
        // A large tile with two targets shows that it is on only behind its icon
        background != iconBackground -> copy(iconBackground = SunnyColor, icon = OnSunnyColor)
        else ->
            copy(
                background = SunnyColor,
                iconBackground = SunnyColor,
                label = OnSunnyColor,
                secondaryLabel = OnSunnyColor,
                icon = OnSunnyColor,
            )
    }
}

/**
 * A lit torch fills its tile with sunlight, from amber at the bottom to pale yellow at the top. Drawn
 * over the sunny fill of [sunnyFor], unless only the icon of the tile shows that it is on.
 */
@Composable
internal fun Modifier.sunlight(spec: TileSpec, uiState: TileUiState, colors: TileColors): Modifier {
    if (spec.spec != FlashlightSpec) return this
    val isLit = uiState.visualState == STATE_ACTIVE && colors.background == colors.iconBackground
    val alpha by animateFloatAsState(if (isLit) 1f else 0f, label = "QSTileSunlight")
    return drawBehind { if (alpha > 0f) drawRect(SunlightBrush, alpha = alpha) }
}

private val SunlightBrush =
    Brush.verticalGradient(
        0f to Color(0xFFFFF4C2),
        .5f to Color(0xFFFFC845),
        1f to Color(0xFFF08400),
    )

private const val NightLightSpec = "night"
private const val LockdownSpec = "lockdown"
private const val FlashlightSpec = "flashlight"
