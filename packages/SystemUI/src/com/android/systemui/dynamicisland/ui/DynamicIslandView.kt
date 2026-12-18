/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.dynamicisland.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.android.systemui.dynamicisland.data.repository.IslandAppearance
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandActionStyle
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandLevel
import com.android.systemui.dynamicisland.domain.model.IslandUiState
import com.android.systemui.dynamicisland.domain.model.replacesTrailingText
import com.android.systemui.res.R
import kotlinx.coroutines.delay

/** The shapes the island passes through. */
private enum class Stage {
    /** The drop: a dot as tall as the island, in the middle of the status bar. */
    Seed,
    /** The small pill in the free middle of the status bar: icon, title, timer. It covers no other icon. */
    Compact,
    /** After a tap: the card, grown out of the drop, as tall as the content needs. */
    Full,
}

/**
 * The GraphiumOS Dynamic Island. It appears as a drop in the middle of the status bar that grows
 * into the pill. A tap shrinks the pill quickly back into the drop, and the card grows out of the
 * drop; closing goes the other way: card into the drop, drop into the pill. It never opens straight
 * into the card. The card keeps the same gap from the top of the screen as the island has, and the
 * same gap from both sides. A camera cutout in the middle is covered by the card too, and the text
 * stays clear of it.
 *
 * @param visible false while it is going back into the middle
 * @param cutoutWidth width of a camera cutout in the middle of the top edge, or 0
 * @param cutoutBottom bottom edge of that cutout, from the top of the screen, or 0
 * @param barHeight the height of the status bar, which the island sits in
 * @param appearance bounciness, width, height and position from Settings
 * @param drop something new that was added: it comes out of the island on the right as a drop
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DynamicIsland(
    state: IslandUiState.Showing,
    visible: Boolean,
    cutoutWidth: Dp,
    cutoutBottom: Dp,
    barHeight: Dp,
    glassAlpha: Float,
    appearance: IslandAppearance,
    drop: IslandContent?,
    onTap: () -> Unit,
    onOpen: () -> Unit,
    onCollapse: () -> Unit,
    onSwipeUp: () -> Unit = onCollapse,
    onCycle: (Int) -> Unit,
    onBoundsChanged: (android.graphics.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state.primary
    val hasMore = state.others.isNotEmpty()

    val wanted =
        when {
            !visible -> Stage.Seed
            state.level == IslandLevel.Full -> Stage.Full
            else -> Stage.Compact
        }
    // Opening: pill -> drop -> card. Closing: card -> drop -> pill. Never straight into the card:
    // something that wants to open at once (an incoming call) is first shown as the pill.
    var stage by remember { mutableStateOf(Stage.Seed) }
    LaunchedEffect(wanted) {
        when (wanted) {
            Stage.Seed -> stage = Stage.Seed
            Stage.Compact -> {
                if (stage == Stage.Full) {
                    stage = Stage.Seed
                    delay(CARD_TO_DROP_MS)
                }
                stage = Stage.Compact
            }
            Stage.Full -> {
                if (stage == Stage.Seed) {
                    stage = Stage.Compact
                    delay(SHOW_PILL_MS)
                }
                if (stage == Stage.Compact) {
                    stage = Stage.Seed
                    delay(PILL_TO_DROP_MS)
                }
                stage = Stage.Full
            }
        }
    }

    // The window is as wide as the screen; only the island itself takes touches (see
    // [onBoundsChanged]), so everything around it keeps working.
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val widthScale = appearance.widthPercent / 100f
        val heightScale = appearance.heightPercent / 100f
        // The status bar row, and the island in it, which is as tall as the drop
        val row = barHeight * heightScale
        val bar = row * ISLAND_HEIGHT_FACTOR
        // The gap between the island and the top of the screen. The card has the same gap at the
        // top and on both sides.
        val islandTop = ((row - bar) / 2).coerceAtLeast(0.dp) + appearance.offsetYDp.dp
        // With a camera in the middle the card covers it, and its text starts below it
        val cameraInset = (cutoutBottom + 2.dp - islandTop - CARD_PADDING_DP.dp).coerceAtLeast(0.dp)
        val density = LocalDensity.current
        val resources = LocalContext.current.resources
        val notificationHeight =
            remember(density) {
                with(density) { resources.getDimensionPixelSize(R.dimen.notification_min_height).toDp() }
            }
        // Position from Settings: sideways in percent of the screen. At the default (the middle)
        // the island keeps 28dp from the screen edges, where the privacy dot is; when it has been
        // moved on purpose it may come closer, down to 8dp.
        val desiredShift = maxWidth * (appearance.offsetXPercent / 100f)
        val edgeMargin = if (appearance.offsetXPercent == 0) 28.dp else 8.dp
        val sizes =
            IslandSizes(
                content, hasMore, cutoutWidth, maxWidth, widthScale, heightScale, notificationHeight,
                shift = desiredShift, edgeMargin = edgeMargin, uniformMargin = islandTop,
                topInset = cameraInset,
            )

        // Animation sensitivity from Settings: 0 is calm and soft, 100 is quick and very bouncy.
        val lively = appearance.animation / 100f
        val damping = 0.9f - 0.6f * lively
        val stiffness = 220f + 480f * lively

        // The pill, which shrinks to the drop. The way to the drop is quick.
        val isPill = stage == Stage.Compact
        // Narrow: app icon and activity only, for music and other long-running things
        val minimal = isPill && state.level == IslandLevel.Minimal
        val width by
            animateDpAsState(
                if (isPill) (if (minimal) sizes.minimalWidth else sizes.compactWidth) else bar,
                if (isPill) spring(dampingRatio = damping, stiffness = stiffness)
                else spring(dampingRatio = 1f, stiffness = FAST_STIFFNESS),
                label = "islandWidth",
            )
        val height by
            animateDpAsState(
                bar,
                spring(dampingRatio = 1f, stiffness = FAST_STIFFNESS),
                label = "islandHeight",
            )
        // The pill stays on the screen: as far as it can go with its current width and the margin
        val maxShift = ((maxWidth - width) / 2 - edgeMargin).coerceAtLeast(0.dp)
        val offsetX = desiredShift.coerceIn(-maxShift, maxShift)
        val top = ((row - height) / 2).coerceAtLeast(0.dp) + appearance.offsetYDp.dp

        // The card, which grows out of the drop and shrinks back into it
        val cardOpen = stage == Stage.Full
        val cardWidthSpring by
            animateDpAsState(
                if (cardOpen) sizes.fullWidth else bar,
                if (cardOpen) spring(dampingRatio = (damping + 0.05f).coerceAtMost(1f), stiffness = stiffness)
                else spring(dampingRatio = 1f, stiffness = FAST_STIFFNESS),
                label = "cardWidth",
            )
        // The bounce must not carry the card past its margin, which is the same all around
        val cardWidth = cardWidthSpring.coerceAtMost(sizes.fullWidth)
        val cardHeight by
            animateDpAsState(
                if (cardOpen) sizes.fullHeight else bar,
                if (cardOpen) spring(dampingRatio = (damping + 0.1f).coerceAtMost(1f), stiffness = stiffness * 0.8f)
                else spring(dampingRatio = 1f, stiffness = FAST_STIFFNESS),
                label = "cardHeight",
            )
        // The card shows while it is open or still bigger than the drop; the pill (or drop) shows
        // when the card is not there, so the two hand over at the drop
        val cardLarge = cardOpen || cardWidth > bar * 1.2f || cardHeight > bar * 1.2f
        val cardAlpha by animateFloatAsState(if (cardLarge) 1f else 0f, tween(70), label = "cardAlpha")
        val pillAlpha by animateFloatAsState(if (cardLarge) 0f else 1f, tween(70), label = "pillAlpha")
        val cardMaxShift = ((maxWidth - cardWidth) / 2 - sizes.cardMargin).coerceAtLeast(0.dp)
        val cardOffsetX =
            (if (cardOpen) desiredShift.coerceIn(-cardMaxShift, cardMaxShift) else offsetX)

        // The drop: something new comes out of the island on the right, bouncing, and goes back
        var lastDrop by remember { mutableStateOf<IslandContent?>(null) }
        if (drop != null) lastDrop = drop
        val dropProgress by
            animateFloatAsState(
                if (drop != null && stage == Stage.Compact) 1f else 0f,
                spring(dampingRatio = (damping * 0.85f).coerceAtLeast(0.25f), stiffness = stiffness * 0.8f),
                label = "islandDrop",
            )
        val shownDrop = lastDrop
        val isDark = isSystemInDarkTheme()
        val islandSurfaceColor =
            if (isDark) Color(0xFF0E1117).copy(alpha = (glassAlpha + 0.16f).coerceAtMost(0.94f))
            else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = (glassAlpha + 0.14f).coerceAtMost(0.95f))
        val islandBorder =
            BorderStroke(
                width = 1.dp,
                brush =
                    Brush.verticalGradient(
                        if (isDark) {
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.06f),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )
                        }
                    ),
            )
        val primaryAccent = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
        if (shownDrop != null && dropProgress > 0.01f) {
            val dropSize = bar
            val dropTint = shownDrop.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            Surface(
                color = islandSurfaceColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = CircleShape,
                border = islandBorder,
                shadowElevation = 6.dp,
                modifier =
                    Modifier.padding(top = (row - dropSize) / 2 + appearance.offsetYDp.dp)
                        .offset(
                            x =
                                (offsetX +
                                        // From behind the pill's right edge to just beside it
                                        lerp(width / 2 - dropSize / 2, width / 2 + 6.dp + dropSize / 2, dropProgress))
                                    // and never off the screen
                                    .coerceAtMost(maxWidth / 2 - dropSize / 2 - 4.dp)
                        )
                        .size(dropSize)
                        .graphicsLayer {
                            val scale = dropProgress.coerceAtLeast(0f)
                            scaleX = scale
                            scaleY = scale
                            alpha = (dropProgress * 2f).coerceIn(0f, 1f)
                        },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ContentIcon(
                        shownDrop.icon,
                        shownDrop.iconIsMonochrome,
                        Modifier.size(dropSize * 0.58f),
                        tint = dropTint,
                    )
                }
            }
        }

        // The touchable area is what can be seen: the pill or drop, and the card
        val shapeRects = remember { arrayOfNulls<android.graphics.Rect>(2) }
        val pillVisible by rememberUpdatedState(pillAlpha > 0.05f)
        val cardVisible by rememberUpdatedState(cardAlpha > 0.05f)
        val view = LocalView.current
        val currentOnTap by rememberUpdatedState(onTap)
        val currentOnOpen by rememberUpdatedState(onOpen)
        val currentOnCollapse by rememberUpdatedState(onCollapse)
        val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
        val currentOnCycle by rememberUpdatedState(onCycle)
        fun reportBounds() {
            val a = shapeRects[0]?.takeIf { pillVisible }
            val b = shapeRects[1]?.takeIf { cardVisible }
            val union =
                when {
                    a != null && b != null -> android.graphics.Rect(a).apply { union(b) }
                    a != null -> a
                    b != null -> b
                    else -> return
                }
            onBoundsChanged(union)
        }
        fun Modifier.islandGestures(): Modifier =
            this.semantics(mergeDescendants = true) {
                    contentDescription = listOfNotNull(content.title, content.subtitle).joinToString(", ")
                }
                .pointerInput(Unit) {
                    var totalY = 0f
                    var triggered = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            totalY = 0f
                            triggered = false
                        },
                        onDragEnd = { triggered = false },
                        onDragCancel = { triggered = false },
                    ) { _, dragAmount ->
                        totalY += dragAmount
                        if (!triggered && totalY < -36f) {
                            triggered = true
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            currentOnSwipeUp()
                        }
                    }
                }
                // Sideways: the next or previous running activity
                .pointerInput(hasMore) {
                    if (!hasMore) return@pointerInput
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (kotlin.math.abs(total) > 60f) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                currentOnCycle(if (total < 0) 1 else -1)
                            }
                        },
                    ) { _, dragAmount ->
                        total += dragAmount
                    }
                }
                .combinedClickable(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        currentOnTap()
                    },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnOpen()
                    },
                )

        // The pill, which shrinks to the drop
        if (pillAlpha > 0.01f) {
            Surface(
                color = islandSurfaceColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape((height / 2).coerceAtLeast(0.dp)),
                border = islandBorder,
                shadowElevation = 6.dp,
                modifier =
                    Modifier.padding(top = top)
                        .offset(x = offsetX)
                        .size(width.coerceAtLeast(0.dp), height.coerceAtLeast(0.dp))
                        .graphicsLayer { alpha = pillAlpha }
                        .onGloballyPositioned {
                            val r = it.boundsInWindow().toAndroidRectF()
                            shapeRects[0] =
                                android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                            reportBounds()
                        }
                        .islandGestures(),
            ) {
                // The pill has a layout of its own fixed width, so nothing re-wraps while it is
                // still growing; the shape clips it. The content only shows once the pill is about
                // its size.
                val pillWidth = if (minimal) sizes.minimalWidth else sizes.compactWidth
                val grown =
                    ((width - bar).value / (pillWidth - bar).value.coerceAtLeast(1f)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize().background(glassSheen(isDark, primaryAccent)))
                if (isPill) {
                    IslandBackgroundEffect(content, Modifier.fillMaxSize())
                }
                AnimatedContent(
                    targetState = if (!isPill) 0 else if (minimal) 2 else 1,
                    modifier = Modifier.graphicsLayer { alpha = grown * grown },
                    transitionSpec = {
                        (fadeIn(tween(120, delayMillis = 110)) togetherWith fadeOut(tween(60)))
                            .using(SizeTransform(clip = false) { _, _ -> snap() })
                    },
                    label = "islandContent",
                ) { shape ->
                    when (shape) {
                        1 -> IslandRow(state, sizes.compactWidth, bar, cutoutWidth)
                        2 -> MinimalRow(state, sizes.minimalWidth, bar, cutoutWidth)
                        else -> Box(Modifier.size(1.dp))
                    }
                }
            }
        }

        // The card, which grows out of the drop (keeps expanded corner at appearance.cornerDp = 48dp)
        if (cardAlpha > 0.01f) {
            Surface(
                color = islandSurfaceColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(minOf(appearance.cornerDp.dp, (cardHeight / 2).coerceAtLeast(0.dp))),
                border = islandBorder,
                shadowElevation = if (cardOpen) 14.dp else 6.dp,
                modifier =
                    Modifier.padding(top = islandTop)
                        .offset(x = cardOffsetX)
                        .size(cardWidth.coerceAtLeast(0.dp), cardHeight.coerceAtLeast(0.dp))
                        .graphicsLayer { alpha = cardAlpha }
                        .onGloballyPositioned {
                            val r = it.boundsInWindow().toAndroidRectF()
                            shapeRects[1] =
                                android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                            reportBounds()
                        }
                        .islandGestures(),
            ) {
                // The content shows as the card opens up
                val opened =
                    ((cardHeight - bar).value / (sizes.fullHeight - bar).value.coerceAtLeast(1f))
                        .coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize().background(glassSheen(isDark, primaryAccent)))
                IslandBackgroundEffect(
                    content,
                    Modifier.fillMaxSize().graphicsLayer { alpha = opened },
                )
                Box(Modifier.graphicsLayer { alpha = opened * opened * opened }) {
                    FullIsland(state, sizes.fullWidth, cameraInset, isDark, currentOnCollapse)
                }
            }
        }
    }
}


/** The longest subtitle the pill shows on the right; a longer one waits for the card. */
private const val SHORT_SUBTITLE_CHARS = 9

/** Soft glass top-edge sheen blended with a whisper of the active accent tint. */
private fun glassSheen(isDark: Boolean, accent: Color) =
    Brush.verticalGradient(
        if (isDark) {
            listOf(
                accent.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.04f),
                Color.Transparent,
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.45f),
                accent.copy(alpha = 0.06f),
                Color.Transparent,
            )
        }
    )
private const val MAX_CARD_WIDTH_DP = 560

// Timing of the steps between the pill and the card, in milliseconds
private const val SHOW_PILL_MS = 450L
private const val PILL_TO_DROP_MS = 110L
private const val CARD_TO_DROP_MS = 200L

/** A quick spring with no bounce, for the moves into the drop. */
private const val FAST_STIFFNESS = 1400f

private const val CARD_PADDING_DP = 16f
private const val HEADER_HEIGHT_DP = 48f
private const val ACTIONS_GAP_DP = 14f
private const val ACTION_HEIGHT_DP = 46f
private const val MEDIA_SEEK_HEIGHT_DP = 54f
private const val PROGRESS_BAR_HEIGHT_DP = 24f
private const val PAGE_DOTS_HEIGHT_DP = 14f

/** The island (and the drop) is this much of the status bar's height. */
private const val ISLAND_HEIGHT_FACTOR = 0.585f

/** The sizes of the island at each stage, for one content. */
private class IslandSizes(
    content: IslandContent,
    hasMore: Boolean,
    cutoutWidth: Dp,
    maxWidth: Dp,
    widthScale: Float,
    heightScale: Float,
    notificationHeight: Dp,
    shift: Dp,
    edgeMargin: Dp,
    uniformMargin: Dp,
    topInset: Dp,
) {
    val compactWidth: Dp
    /** The narrow island: app icon, the camera, the activity. */
    val minimalWidth: Dp
    val fullWidth: Dp
    val fullHeight: Dp

    /** The gap between the card and the screen: the same at the top, the left and the right. */
    val cardMargin: Dp = uniformMargin
    val cardTop: Dp = uniformMargin

    init {
        // Rough text widths in dp; a little generous so a title is not cut off
        val title = minOf(content.title.length, 16) * 7.3f
        val timer = if (content.chronometerBase != null) 40f else 0f
        // Without a timer the pill shows a short subtitle on the right, unless a rich animation
        // communicates the status visually instead of redundant words ("On", "Connected").
        val hideSubtitleText = content.animation.replacesTrailingText() && content.shortLabel == null
        val shortSubtitle =
            if (content.chronometerBase == null && !hideSubtitleText) {
                (content.shortLabel ?: content.subtitle?.takeIf { it.length <= SHORT_SUBTITLE_CHARS })
                    ?.let { it.length * 6.4f + 8f } ?: 0f
            } else {
                0f
            }
        val badge = if (hasMore) 22f else 0f
        val camera = if (cutoutWidth > 0.dp) cutoutWidth.value + 16f else 6f
        val appBadge = if (content.badge != null) 21f else 0f
        val hasBtBatteryBar =
            content.source == IslandSourceType.CONNECTIVITY &&
                content.progress != null &&
                content.animation == IslandAnimation.SignalWave
        val animWidth =
            when {
                hasBtBatteryBar -> 28f
                content.animation != IslandAnimation.None -> 22f
                else -> 0f
            }
        val privacyDot = if (hasMore) 11f else 0f
        // The pill has two equal halves around the camera, so it is twice the wider half
        val leftHalf = 20f + 6f + appBadge + title
        val rightHalf = timer + shortSubtitle + animWidth + privacyDot + badge
        val wanted =
            if (cutoutWidth > 0.dp) 22f + 2 * maxOf(leftHalf, rightHalf) + camera
            else 22f + leftHalf + rightHalf + camera
        // The pill stays in the free middle of the status bar, where it covers no other icon: a
        // little under half the screen. With a camera in the middle, it needs room for the title
        // on one side of it and the timer on the other.
        val freeMiddle = maxOf(maxWidth.value * 0.42f, cutoutWidth.value + 150f)
        compactWidth =
            (wanted.coerceIn(84f, freeMiddle) * widthScale)
                .coerceIn(84f, maxOf(maxWidth.value - 16f, 84f))
                .dp
        // icon and bars on either side of the camera (or side by side without one)
        minimalWidth = (2 * 10f + 18f + 16f + (if (content.badge != null) 21f else 0f) + (if (cutoutWidth > 0.dp) cutoutWidth.value + 16f else 8f)).dp

        // Every opened card has the same width and the height of a notification, so the island
        // looks the same whatever it shows. It never reaches the corners, where the
        // privacy dot is, and is never narrower than the pill it grows from.
        // When the island has been moved sideways the card gets narrower, so it still fits on
        // the screen at that position (but not narrower than it needs to be useful).
        val room = maxWidth.value - 2f * (kotlin.math.abs(shift.value) + edgeMargin.value)
        // With several buttons the card needs more room for the title (media: previous, pause, next)
        val minCard = if (content.actions.size >= 2) 270f else 230f
        fullWidth =
            if (shift.value == 0f) {
                // The card has the same margin on the left, the right and the top
                (maxWidth - uniformMargin * 2).coerceIn(minCard.dp, MAX_CARD_WIDTH_DP.dp)
            } else {
                // A moved island keeps its own width, so the card can still move with it
                (320f * widthScale)
                    .coerceAtMost(room)
                    .coerceAtLeast(maxOf(minCard, compactWidth.value + 16f))
                    .coerceAtMost(maxOf(maxWidth.value - 2f * edgeMargin.value, compactWidth.value))
                    .dp
            }
        // The card is as tall as its content needs: the header, a progress/seek bar, a row of
        // buttons, and page dots when multiple activities are active.
        val actionsRow = if (content.actions.isNotEmpty()) ACTIONS_GAP_DP + ACTION_HEIGHT_DP else 0f
        val progress =
            when {
                content.durationMs > 0L -> MEDIA_SEEK_HEIGHT_DP
                content.progress != null -> PROGRESS_BAR_HEIGHT_DP
                else -> 0f
            }
        val pageDots = if (hasMore) PAGE_DOTS_HEIGHT_DP else 0f
        fullHeight =
            ((2 * CARD_PADDING_DP + HEADER_HEIGHT_DP + progress + actionsRow + pageDots) * heightScale).dp +
                topInset
    }
}

/**
 * The narrow island for something that runs for long: the app icon left of the camera and the
 * activity (music bars) right of it, so most of the status bar stays free.
 */
@Composable
private fun MinimalRow(state: IslandUiState.Showing, width: Dp, height: Dp, cutoutWidth: Dp) {
    val content = state.primary
    val iconSize = (height.value * 0.7f).coerceIn(12f, 20f).dp
    val iconTint = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
    val accentPrimary = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.requiredWidth(width).height(height).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContentIcon(content.icon, content.iconIsMonochrome, Modifier.size(iconSize), tint = iconTint)
        content.badge?.let {
            Spacer(Modifier.width(3.dp))
            ContentIcon(it, content.badgeIsMonochrome, Modifier.size(iconSize), tint = iconTint)
        }
        Spacer(Modifier.weight(1f))
        // Only the activity, no text: bespoke animation, progress ring, or accent dot
        val progress = content.progress
        when {
            content.animation != IslandAnimation.None ->
                IslandTrailingAnimation(
                    animation = content.animation,
                    color = accentPrimary,
                    progress = progress,
                    animKey = content.key,
                    modifier = Modifier.width(18.dp).height(iconSize),
                )
            progress != null ->
                CircularProgressIndicator(
                    progress = { progress },
                    color = accentPrimary,
                    modifier = Modifier.size(iconSize),
                    strokeWidth = 2.dp,
                )
            else -> Box(Modifier.size(6.dp).background(accentPrimary, CircleShape))
        }
    }
}

/**
 * The small pill. Left of the camera: icon and title. Right of the camera: the timer (or a short
 * subtitle) and how many more activities there are.
 */
@Composable
private fun IslandRow(
    state: IslandUiState.Showing,
    width: Dp,
    height: Dp,
    cutoutWidth: Dp,
) {
    val content = state.primary
    val timer = chronometerText(content.chronometerBase, content.countDown)
    val iconSize = (height.value * 0.6f).coerceIn(12f, 20f).dp
    val iconTint = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
    val accentPrimary = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.requiredWidth(width).height(height).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // With a camera: two equal halves with the camera gap exactly in the middle. The pill is
        // centered over the camera, so the gap lines up with it and no text goes under it.
        // Without a camera the title may use all the room the right side does not need.
        val split = cutoutWidth > 0.dp
        // Left of the camera: icon and title, pushed towards the camera; a long title ends in "…"
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = if (split) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContentIcon(
                content.icon,
                content.iconIsMonochrome,
                Modifier.size(iconSize),
                tint = iconTint,
                animateKey = content.key,
            )
            content.badge?.let {
                Spacer(Modifier.width(3.dp))
                ContentIcon(it, content.badgeIsMonochrome, Modifier.size(iconSize), tint = iconTint)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = content.title.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        // The camera
        Spacer(Modifier.width(if (cutoutWidth > 0.dp) cutoutWidth + 16.dp else 6.dp))
        // Right of the camera: animation (replacing redundant words on short events), timer or label
        Row(
            modifier = if (split) Modifier.weight(1f) else Modifier,
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hideSubtitleText =
                content.animation.replacesTrailingText() && content.shortLabel == null
            val trailing =
                timer ?: content.shortLabel
                    ?: if (hideSubtitleText) null
                    else content.subtitle?.toString()?.takeIf { it.length <= SHORT_SUBTITLE_CHARS }
            if (trailing != null) {
                Text(
                    text = trailing,
                    style =
                        MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = if (timer != null) "tnum" else null,
                        ),
                    fontWeight = if (timer != null) FontWeight.Bold else FontWeight.Medium,
                    color = if (timer != null) accentPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            val hasBtBatteryBar =
                content.source == IslandSourceType.CONNECTIVITY &&
                    content.progress != null &&
                    content.animation == IslandAnimation.SignalWave
            if (hasBtBatteryBar) {
                if (trailing != null) Spacer(Modifier.width(6.dp))
                MiniBatteryBar(
                    color = accentPrimary,
                    level = content.progress ?: 0f,
                    modifier = Modifier.width(22.dp).height(11.dp),
                )
            } else if (content.animation != IslandAnimation.None) {
                if (trailing != null) Spacer(Modifier.width(6.dp))
                IslandTrailingAnimation(
                    animation = content.animation,
                    color = accentPrimary,
                    progress = content.progress,
                    animKey = content.key,
                    modifier = Modifier.width(18.dp).height(iconSize),
                )
            }
            // Camera, microphone or other privacy use behind this activity stays visible as a dot
            if (content.source != IslandSourceType.PRIVACY_RECORDING &&
                state.others.any { it.source == IslandSourceType.PRIVACY_RECORDING }
            ) {
                Spacer(Modifier.width(5.dp))
                Box(Modifier.size(6.dp).background(PrivacyGreen, CircleShape))
            }
            if (state.others.isNotEmpty()) {
                Spacer(Modifier.width(5.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentPrimary.copy(alpha = 0.2f),
                ) {
                    Text(
                        text = "+${state.others.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentPrimary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

/**
 * The opened island: framed artwork/icon with overlaid corner badge, bold title & subtitle,
 * tabular-numeral live timer pill, sleek gradient seek/progress bar, and tactile expressive action
 * pills inside the 48dp rounded card.
 */
@Composable
private fun FullIsland(
    state: IslandUiState.Showing,
    width: Dp,
    topInset: Dp,
    isDark: Boolean,
    onCollapse: () -> Unit,
) {
    val content = state.primary
    val timer = chronometerText(content.chronometerBase, content.countDown)
    val iconTint = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val accentPrimary = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Column(
        modifier =
            Modifier.requiredWidth(width)
                .fillMaxHeight()
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = CARD_PADDING_DP.dp + topInset,
                    bottom = CARD_PADDING_DP.dp,
                ),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(HEADER_HEIGHT_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Framed icon / artwork container with optional corner badge overlay
            Box(modifier = Modifier.size(46.dp)) {
                val frameShape = if (content.iconIsMonochrome) CircleShape else RoundedCornerShape(15.dp)
                val frameBg =
                    if (content.iconIsMonochrome) accentPrimary.copy(alpha = if (isDark) 0.18f else 0.14f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                val frameBorder =
                    BorderStroke(
                        width = 1.dp,
                        color =
                            if (content.iconIsMonochrome) accentPrimary.copy(alpha = 0.30f)
                            else Color.White.copy(alpha = if (isDark) 0.14f else 0.45f),
                    )
                Surface(
                    shape = frameShape,
                    color = frameBg,
                    border = frameBorder,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ContentIcon(
                            content.icon,
                            content.iconIsMonochrome,
                            if (content.iconIsMonochrome) Modifier.size(24.dp)
                            else Modifier.fillMaxSize().clip(frameShape),
                            tint = iconTint,
                            animateKey = content.key,
                        )
                    }
                }
                content.badge?.let { badgeDrawable ->
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) Color(0xFF1A1F29) else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.2.dp, accentPrimary.copy(alpha = 0.45f)),
                        shadowElevation = 2.dp,
                        modifier = Modifier.size(20.dp).align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ContentIcon(
                                badgeDrawable,
                                content.badgeIsMonochrome,
                                Modifier.size(if (content.badgeIsMonochrome) 12.dp else 16.dp),
                                tint = iconTint,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(13.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = content.title.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                content.subtitle?.let {
                    Text(
                        text = it.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (content.animation != IslandAnimation.None) {
                Spacer(Modifier.width(8.dp))
                IslandTrailingAnimation(
                    animation = content.animation,
                    color = accentPrimary,
                    progress = content.progress,
                    animKey = content.key,
                    modifier = Modifier.width(24.dp).height(22.dp),
                )
            }
            if (timer != null) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentPrimary.copy(alpha = if (isDark) 0.20f else 0.14f),
                    border = BorderStroke(0.8.dp, accentPrimary.copy(alpha = 0.28f)),
                ) {
                    Text(
                        text = timer,
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                        fontWeight = FontWeight.Bold,
                        color = accentPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (state.others.isNotEmpty()) {
                // "1/3": which activity this is, swipe sideways for the others
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = "${state.position + 1}/${state.others.size + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }
        if (content.durationMs > 0L) {
            Spacer(Modifier.height(10.dp))
            MediaSeekBar(content = content, accentColor = accentPrimary)
            Spacer(Modifier.height(4.dp))
        } else {
            content.progress?.let { progressVal ->
                Spacer(Modifier.height(10.dp))
                val smoothProgress by
                    animateFloatAsState(
                        targetValue = progressVal.coerceIn(0f, 1f),
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 300f),
                        label = "islandProgress",
                    )
                val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.12f)
                Canvas(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 2.dp)
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                ) {
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColor, size = size, cornerRadius = corner)
                    val activeW = (size.width * smoothProgress).coerceIn(0f, size.width)
                    if (activeW > 0f) {
                        drawRoundRect(
                            brush =
                                Brush.horizontalGradient(
                                    listOf(accentPrimary.copy(alpha = 0.78f), accentPrimary)
                                ),
                            size = Size(activeW, size.height),
                            cornerRadius = corner,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
            }
        }
        if (content.actions.isNotEmpty()) {
            Spacer(Modifier.height(ACTIONS_GAP_DP.dp))
            // Two buttons show icon and label. A 3-button call card shows compact icon+label so
            // Hang up, Mute, and Audio Route each show both their icon and label cleanly.
            val mode =
                when {
                    content.actions.size <= 2 -> ActionMode.IconAndLabel
                    content.actions.size == 3 &&
                        content.actions.any { it.style != IslandActionStyle.Neutral } ->
                        ActionMode.CompactIconAndLabel
                    content.actions.any { it.style != IslandActionStyle.Neutral } -> ActionMode.LabelOnly
                    else -> ActionMode.IconOnly
                }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content.actions.forEach { ActionButton(it, mode, isDark, onCollapse, Modifier.weight(1f)) }
            }
        }
        if (state.others.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            PageDots(count = state.others.size + 1, active = state.position)
        }
    }
}

/** Interactive media seek bar with live elapsed and total timestamps. */
@Composable
private fun MediaSeekBar(content: IslandContent, accentColor: Color) {
    val durationMs = content.durationMs.coerceAtLeast(1L)
    val seekCallback by rememberUpdatedState(content.onSeekTo)
    val view = LocalView.current
    var dragging by remember(content.key) { mutableStateOf(false) }
    var dragFraction by remember(content.key) { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableIntStateOf(1) }
    var pendingSeekMs by remember(content.key, content.positionMs, content.playbackPositionUpdatedAt) {
        mutableStateOf<Long?>(null)
    }
    var now by remember(content.key, content.positionMs, content.playbackPositionUpdatedAt) {
        mutableLongStateOf(SystemClock.elapsedRealtime())
    }
    LaunchedEffect(content.key, content.positionMs, content.playbackPositionUpdatedAt) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500L)
        }
    }
    val elapsedSinceUpdate =
        if (content.playbackPositionUpdatedAt > 0L) {
            (now - content.playbackPositionUpdatedAt).coerceAtLeast(0L)
        } else {
            0L
        }
    val livePositionMs =
        pendingSeekMs ?: (content.positionMs + elapsedSinceUpdate).coerceIn(0L, durationMs)
    val fraction =
        if (dragging) dragFraction else (livePositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val displayPositionMs =
        if (dragging) (dragFraction * durationMs).toLong().coerceIn(0L, durationMs) else livePositionMs
    val trackBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val canSeek = content.onSeekTo != null
    val density = LocalDensity.current
    val thumbInsetPx = with(density) { 6.dp.toPx() }
    fun xToFraction(x: Float): Float {
        val usable = (barWidthPx - 2f * thumbInsetPx).coerceAtLeast(1f)
        return ((x - thumbInsetPx) / usable).coerceIn(0f, 1f)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        val gestureModifier =
            if (canSeek) {
                Modifier.pointerInput(content.key, durationMs) {
                        detectTapGestures { offset ->
                            val f = xToFraction(offset.x)
                            val targetMs = (f * durationMs).toLong().coerceIn(0L, durationMs)
                            pendingSeekMs = targetMs
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            seekCallback?.invoke(targetMs)
                        }
                    }
                    .pointerInput(content.key, durationMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                dragFraction = xToFraction(offset.x)
                            },
                            onDragEnd = {
                                dragging = false
                                val targetMs =
                                    (dragFraction * durationMs).toLong().coerceIn(0L, durationMs)
                                pendingSeekMs = targetMs
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                seekCallback?.invoke(targetMs)
                            },
                            onDragCancel = { dragging = false },
                        ) { change, _ ->
                            change.consume()
                            dragFraction = xToFraction(change.position.x)
                        }
                    }
            } else {
                Modifier
            }
        val isPlaying = content.playbackPositionUpdatedAt > 0L
        val waveAmplitude by
            animateDpAsState(
                if (isPlaying && !dragging) 3.dp else 0.dp,
                spring(dampingRatio = 0.8f, stiffness = 200f),
                label = "waveAmplitude",
            )
        val wavePhase by
            androidx.compose.animation.core
                .rememberInfiniteTransition(label = "wave")
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 6.2831855f,
                    animationSpec =
                        androidx.compose.animation.core.infiniteRepeatable(
                            androidx.compose.animation.core.tween(
                                1600,
                                easing = androidx.compose.animation.core.LinearEasing,
                            )
                        ),
                    label = "wavePhase",
                )
        Canvas(
            modifier =
                Modifier.fillMaxWidth()
                    .height(28.dp)
                    .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                    .then(gestureModifier)
        ) {
            // A wave, as in the media controls of Android: it moves while the music plays, and
            // is straight when paused or while it is dragged. What is left to play is straight.
            val inset = if (canSeek) thumbInsetPx else 0f
            val trackWidth = (size.width - 2f * inset).coerceAtLeast(1f)
            val cy = size.height / 2f
            val stroke = 4.dp.toPx()
            val activeWidth = (trackWidth * fraction).coerceIn(0f, trackWidth)
            val cx = (inset + activeWidth).coerceIn(inset, inset + trackWidth)
            val amplitude = waveAmplitude.toPx()
            val wavelength = 18.dp.toPx()

            drawLine(
                color = trackBg,
                start = Offset(cx, cy),
                end = Offset(inset + trackWidth, cy),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            if (activeWidth > 0f) {
                val wave = androidx.compose.ui.graphics.Path()
                var x = inset
                wave.moveTo(x, cy + amplitude * kotlin.math.sin(wavePhase - (x - inset) * 6.2831855f / wavelength))
                while (x < cx) {
                    x = (x + 2.dp.toPx()).coerceAtMost(cx)
                    // The wave starts flat at the left and is full height after a short way
                    val grow = ((x - inset) / (24.dp.toPx())).coerceIn(0f, 1f)
                    wave.lineTo(
                        x,
                        cy + amplitude * grow *
                            kotlin.math.sin(wavePhase - (x - inset) * 6.2831855f / wavelength),
                    )
                }
                drawPath(
                    path = wave,
                    brush =
                        Brush.horizontalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.78f), accentColor),
                            startX = inset,
                            endX = (inset + activeWidth).coerceAtLeast(inset + 1f),
                        ),
                    style =
                        androidx.compose.ui.graphics.drawscope.Stroke(
                            width = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        ),
                )
            }
            if (canSeek) {
                // The handle: a bar across the wave, taller while it is dragged
                val barHeight = (if (dragging) 24.dp else 20.dp).toPx()
                val barWidth = (if (dragging) 6.dp else 4.dp).toPx()
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(cx - barWidth / 2f, cy - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(displayPositionMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Animated page dots indicating the current position when multiple activities are active. */
@Composable
private fun PageDots(count: Int, active: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val primary = MaterialTheme.colorScheme.primary
        val inactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        for (i in 0 until count) {
            val selected = i == active
            val dotWidth by
                animateDpAsState(
                    if (selected) 14.dp else 5.dp,
                    spring(dampingRatio = 0.75f, stiffness = 600f),
                    label = "pageDot$i",
                )
            Box(
                Modifier.width(dotWidth)
                    .height(5.dp)
                    .background(if (selected) primary else inactive, RoundedCornerShape(50))
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** What an action button shows. */
private enum class ActionMode {
    IconAndLabel,
    CompactIconAndLabel,
    LabelOnly,
    IconOnly,
}

private val ActionGreen = Color(0xFF16A34A)
private val ActionRed = Color(0xFFDC2626)

/**
 * An expressive action pill: rich green/red for call actions and frosted tonal glass for media
 * and utility controls, with spring press feedback and subtle glass rim borders.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionButton(
    action: IslandAction,
    mode: ActionMode,
    isDark: Boolean,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by
        animateFloatAsState(
            targetValue = if (pressed) 0.94f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 700f),
            label = "actionScale",
        )
    val container: Color
    val onContainer: Color
    val borderColor: Color
    when (action.style) {
        IslandActionStyle.Positive -> {
            container = ActionGreen
            onContainer = Color.White
            borderColor = Color.White.copy(alpha = 0.22f)
        }
        IslandActionStyle.Negative -> {
            container = ActionRed
            onContainer = Color.White
            borderColor = Color.White.copy(alpha = 0.22f)
        }
        IslandActionStyle.Neutral -> {
            container =
                if (isDark) Color.White.copy(alpha = 0.11f)
                else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
            onContainer =
                if (isDark) Color.White
                else MaterialTheme.colorScheme.onSecondaryContainer
            borderColor =
                if (isDark) Color.White.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
        }
    }
    Surface(
        color = container,
        contentColor = onContainer,
        shape = RoundedCornerShape((ACTION_HEIGHT_DP / 2).dp),
        border = BorderStroke(0.8.dp, borderColor),
        modifier =
            modifier
                .height(ACTION_HEIGHT_DP.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .semantics { contentDescription = action.label.toString() }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        action.onClick()
                        if (action.collapseOnClick) onCollapse()
                    },
                ),
    ) {
        val compact = mode == ActionMode.CompactIconAndLabel
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = if (compact) 8.dp else 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showText = mode != ActionMode.IconOnly || action.icon == null
            if (action.icon != null && mode != ActionMode.LabelOnly) {
                val bitmap = remember(action.icon) { action.icon.toBitmap().asImageBitmap() }
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(onContainer),
                    modifier = Modifier.size(if (compact) 17.dp else 20.dp),
                )
            }
            if (showText) {
                if (action.icon != null && mode != ActionMode.LabelOnly) {
                    Spacer(Modifier.width(if (compact) 5.dp else 8.dp))
                }
                Text(
                    text = action.label.toString(),
                    style =
                        if (compact) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A green dot that softly grows and fades, for a call that is going on. */
@Composable
private fun PulseDot(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by
        transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulseScale",
        )
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize(0.6f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.5f + 0.5f * scale
                }
                .background(CallGreen, CircleShape)
        )
    }
}

private val CallGreen = Color(0xFF34C759)

/** Four bars that rise and fall out of step, like a music equalizer. */
@Composable
private fun MusicBars(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "musicBars")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(0, 260, 120, 380).forEachIndexed { i, offset ->
            val level by
                transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            tween(380 + i * 70, easing = FastOutSlowInEasing),
                            RepeatMode.Reverse,
                            StartOffset(offset),
                        ),
                    label = "musicBar$i",
                )
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight(level)
                    .background(color, RoundedCornerShape(50))
            )
        }
    }
}

/** Ambient background animation for charging, low battery, flashlight, and DND. */
@Composable
private fun IslandBackgroundEffect(content: IslandContent, modifier: Modifier) {
    val accent = content.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    when (content.animation) {
        IslandAnimation.Charging -> ChargingWave(content.progress ?: 0f, modifier)
        IslandAnimation.LowBatteryAlert -> AmbientPulseGlow(accent, 0.24f, 1100, modifier)
        IslandAnimation.FlashBeam -> AmbientPulseGlow(accent, 0.20f, 1400, modifier)
        IslandAnimation.DndMoon -> AmbientPulseGlow(accent, 0.16f, 1800, modifier)
        else -> {}
    }
}

/** Dispatches the right-side compact/header animation for an [IslandAnimation]. */
@Composable
private fun IslandTrailingAnimation(
    animation: IslandAnimation,
    color: Color,
    progress: Float?,
    animKey: String,
    modifier: Modifier,
) {
    when (animation) {
        IslandAnimation.Music -> MusicBars(color, modifier)
        IslandAnimation.Pulse -> PulseDot(modifier)
        IslandAnimation.Charging -> ChargingBoltGlyph(ChargingGreen, modifier)
        IslandAnimation.SignalWave -> SignalWaveGlyph(color, modifier)
        IslandAnimation.ShieldPulse -> ShieldPulseGlyph(color, modifier)
        IslandAnimation.FlashBeam -> FlashBeamGlyph(color, modifier)
        IslandAnimation.DndMoon -> DndMoonGlyph(color, modifier)
        IslandAnimation.LowBatteryAlert -> LowBatteryGlyph(color, progress ?: 0.15f, modifier)
        IslandAnimation.RecordingDot -> RecordingDotGlyph(color, modifier)
        IslandAnimation.CheckBurst -> CheckBurstGlyph(color, animKey, modifier)
        IslandAnimation.None -> {}
    }
}

/** Soft breathing radial glow behind the island content. */
@Composable
private fun AmbientPulseGlow(color: Color, maxAlpha: Float, durationMs: Int, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "ambientGlow")
    val pulse by
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMs, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "ambientPulse",
        )
    Canvas(modifier) {
        val radius = maxOf(size.width, size.height) * 0.75f
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(color.copy(alpha = maxAlpha * pulse), Color.Transparent),
                    center = Offset(size.width * 0.8f, size.height * 0.5f),
                    radius = radius.coerceAtLeast(1f),
                )
        )
    }
}

/** Concentric wireless signal arcs rippling outward (Wi-Fi, Hotspot, Bluetooth). */
@Composable
private fun SignalWaveGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "signalWave")
    val t by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
            label = "signalT",
        )
    Canvas(modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.78f
        val maxR = minOf(size.width, size.height) * 0.62f
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = color, radius = 1.9.dp.toPx(), center = Offset(cx, cy))
        for (i in 0..2) {
            val p = (t + i / 3f) % 1f
            val r = maxR * (0.28f + 0.72f * p)
            val a = (1f - p).coerceIn(0f, 1f) * 0.9f
            drawArc(
                color = color.copy(alpha = a),
                startAngle = -140f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = stroke,
            )
        }
    }
}

/** Expanding security pulse ring around a glowing core (VPN, Lockdown). */
@Composable
private fun ShieldPulseGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "shieldPulse")
    val p by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)),
            label = "shieldP",
        )
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = minOf(size.width, size.height) * 0.46f
        val stroke = Stroke(width = 1.6.dp.toPx())
        drawCircle(
            color = color.copy(alpha = (1f - p) * 0.7f),
            radius = maxR * (0.4f + 0.6f * p),
            center = center,
            style = stroke,
        )
        drawCircle(color = color.copy(alpha = 0.28f), radius = maxR * 0.58f, center = center)
        drawCircle(color = color, radius = maxR * 0.30f, center = center)
    }
}

/** Warm radiating flashlight sun/beam rays gently breathing. */
@Composable
private fun FlashBeamGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "flashBeam")
    val pulse by
        transition.animateFloat(
            initialValue = 0.65f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "flashPulse",
        )
    val rotation by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 60f,
            animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)),
            label = "flashRot",
        )
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = minOf(size.width, size.height) * 0.48f
        val innerR = maxR * 0.50f
        val outerR = maxR * (0.78f + 0.22f * pulse)
        drawCircle(color = color.copy(alpha = 0.25f * pulse), radius = maxR, center = Offset(cx, cy))
        drawCircle(color = color, radius = maxR * 0.34f, center = Offset(cx, cy))
        val rayWidth = 1.6.dp.toPx()
        for (i in 0 until 6) {
            val angle = Math.toRadians((i * 60.0) + rotation)
            val cos = kotlin.math.cos(angle).toFloat()
            val sin = kotlin.math.sin(angle).toFloat()
            drawLine(
                color = color.copy(alpha = 0.9f * pulse),
                start = Offset(cx + cos * innerR, cy + sin * innerR),
                end = Offset(cx + cos * outerR, cy + sin * outerR),
                strokeWidth = rayWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Calming crescent-moon halo for Do Not Disturb. */
@Composable
private fun DndMoonGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "dndMoon")
    val breathe by
        transition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "dndBreathe",
        )
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) * 0.36f
        drawCircle(
            color = color.copy(alpha = 0.22f * breathe),
            radius = r * (1.15f + 0.25f * breathe),
            center = Offset(cx, cy),
        )
        // Crescent drawn via sweeping thick arc
        val arcStroke = Stroke(width = r * 0.58f, cap = StrokeCap.Round)
        drawArc(
            color = color,
            startAngle = 40f,
            sweepAngle = 215f,
            useCenter = false,
            topLeft = Offset(cx - r * 0.72f, cy - r * 0.72f),
            size = Size(r * 1.44f, r * 1.44f),
            style = arcStroke,
        )
    }
}

/** Smooth mini battery bar for Bluetooth device battery levels in the compact pill. */
@Composable
private fun MiniBatteryBar(color: Color, level: Float, modifier: Modifier) {
    val smoothLevel by
        animateFloatAsState(
            targetValue = level.coerceIn(0f, 1f),
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f),
            label = "btBatteryLevel",
        )
    Canvas(modifier) {
        val capW = 1.8.dp.toPx()
        val gap = 1.2.dp.toPx()
        val bodyW = (size.width - capW - gap).coerceAtLeast(4f)
        val bodyH = size.height
        val strokeW = 1.2.dp.toPx()
        val corner = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        drawRoundRect(
            color = color.copy(alpha = 0.7f),
            topLeft = Offset.Zero,
            size = Size(bodyW, bodyH),
            cornerRadius = corner,
            style = Stroke(width = strokeW),
        )
        val capH = bodyH * 0.45f
        drawRoundRect(
            color = color.copy(alpha = 0.7f),
            topLeft = Offset(bodyW + gap, (bodyH - capH) / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
        val pad = strokeW + 0.8.dp.toPx()
        val innerW = (bodyW - 2f * pad).coerceAtLeast(1f)
        val innerH = (bodyH - 2f * pad).coerceAtLeast(1f)
        val fillW = (innerW * smoothLevel).coerceAtLeast(1.5.dp.toPx().coerceAtMost(innerW))
        drawRoundRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(fillW, innerH),
            cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx()),
        )
    }
}

/** Mini battery gauge with pulsing low fill bar for Low Battery alerts. */
@Composable
private fun LowBatteryGlyph(color: Color, level: Float, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "lowBattery")
    val pulse by
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "lowBatPulse",
        )
    Canvas(modifier) {
        val capW = 2.dp.toPx()
        val bodyW = (size.width - capW - 1.5.dp.toPx()).coerceAtLeast(4f)
        val bodyH = minOf(size.height * 0.62f, 11.dp.toPx())
        val top = (size.height - bodyH) / 2f
        val strokeW = 1.4.dp.toPx()
        val corner = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        drawRoundRect(
            color = color.copy(alpha = 0.75f),
            topLeft = Offset(0f, top),
            size = Size(bodyW, bodyH),
            cornerRadius = corner,
            style = Stroke(width = strokeW),
        )
        // Battery terminal cap
        val capH = bodyH * 0.45f
        drawRoundRect(
            color = color.copy(alpha = 0.75f),
            topLeft = Offset(bodyW + 1.dp.toPx(), top + (bodyH - capH) / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
        // Pulsing low fill bar
        val pad = strokeW + 1.dp.toPx()
        val fillMaxW = (bodyW - pad * 2f).coerceAtLeast(2f)
        val fillW = (fillMaxW * level.coerceIn(0.18f, 0.35f))
        drawRoundRect(
            color = color.copy(alpha = pulse),
            topLeft = Offset(pad, top + pad),
            size = Size(fillW, (bodyH - pad * 2f).coerceAtLeast(2f)),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
    }
}

/** Pulsing mini charging bolt glyph on the right side of the charging pill. */
@Composable
private fun ChargingBoltGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "chargingBolt")
    val pulse by
        transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "boltPulse",
        )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path =
            Path().apply {
                moveTo(w * 0.58f, h * 0.08f)
                lineTo(w * 0.24f, h * 0.54f)
                lineTo(w * 0.50f, h * 0.54f)
                lineTo(w * 0.40f, h * 0.92f)
                lineTo(w * 0.76f, h * 0.44f)
                lineTo(w * 0.50f, h * 0.44f)
                close()
            }
        drawPath(path, color.copy(alpha = pulse))
    }
}

/** Pulsing recording / privacy beacon dot with expanding outer ring. */
@Composable
private fun RecordingDotGlyph(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "recordingDot")
    val p by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing)),
            label = "recP",
        )
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = minOf(size.width, size.height) * 0.44f
        drawCircle(
            color = color.copy(alpha = (1f - p) * 0.55f),
            radius = maxR * (0.45f + 0.55f * p),
            center = center,
        )
        drawCircle(color = color, radius = maxR * 0.42f, center = center)
    }
}

/** Spring-drawn checkmark stroke with expanding burst ring for quick confirmations / OTP codes. */
@Composable
private fun CheckBurstGlyph(color: Color, animKey: String, modifier: Modifier) {
    val progress = remember(animKey) { Animatable(0f) }
    LaunchedEffect(animKey) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    val p = progress.value
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) * 0.46f
        if (p < 1f) {
            drawCircle(
                color = color.copy(alpha = (1f - p) * 0.65f),
                radius = r * (0.4f + 0.6f * p),
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p1 = Offset(size.width * 0.22f, size.height * 0.52f)
        val p2 = Offset(size.width * 0.43f, size.height * 0.74f)
        val p3 = Offset(size.width * 0.80f, size.height * 0.28f)
        val path = Path()
        if (p > 0f) {
            path.moveTo(p1.x, p1.y)
            val seg1 = (p / 0.45f).coerceIn(0f, 1f)
            val mid = Offset(p1.x + (p2.x - p1.x) * seg1, p1.y + (p2.y - p1.y) * seg1)
            path.lineTo(mid.x, mid.y)
            if (p > 0.45f) {
                val seg2 = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                val end = Offset(p2.x + (p3.x - p2.x) * seg2, p2.y + (p3.y - p2.y) * seg2)
                path.lineTo(end.x, end.y)
            }
            drawPath(path, color = color, style = stroke)
        }
    }
}

/**
 * Charging: the island fills from the left up to the battery level, and the edge of the fill
 * moves like the surface of water.
 */
@Composable
private fun ChargingWave(level: Float, modifier: Modifier) {
    val smoothLevel by
        animateFloatAsState(
            targetValue = level.coerceIn(0f, 1f),
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 220f),
            label = "chargingLevel",
        )
    val transition = rememberInfiniteTransition(label = "chargingWave")
    val phase by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
            label = "wavePhase",
        )
    Canvas(modifier) {
        val fill = size.width * smoothLevel
        val amplitude = size.height * 0.10f
        val waves = 1.5f
        val path = Path()
        path.moveTo(0f, 0f)
        val steps = 24
        for (i in 0..steps) {
            val y = size.height * i / steps
            val x = fill + amplitude * kotlin.math.sin(phase + 2f * Math.PI.toFloat() * waves * i / steps)
            path.lineTo(x.coerceAtLeast(0f), y)
        }
        path.lineTo(0f, size.height)
        path.close()
        drawPath(path, ChargingGreen.copy(alpha = 0.38f))
    }
}

private val ChargingGreen = Color(0xFF34C759)

/** The color of the privacy indicator. */
private val PrivacyGreen = Color(0xFF3DDC84)

/** App icons keep their colors; one-color glyphs take the island's tint color. */
@Composable
private fun ContentIcon(
    icon: Drawable?,
    monochrome: Boolean,
    modifier: Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    animateKey: String? = null,
) {
    if (icon == null) return
    val bitmap = remember(icon) { icon.toBitmap().asImageBitmap() }
    val scale = remember(animateKey) { Animatable(if (animateKey != null) 0.65f else 1f) }
    if (animateKey != null) {
        LaunchedEffect(animateKey) {
            scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 520f))
        }
    }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = if (monochrome) ContentScale.Fit else ContentScale.Crop,
        colorFilter = if (monochrome) ColorFilter.tint(tint) else null,
        modifier =
            if (animateKey != null) {
                modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
            } else {
                modifier
            },
    )
}

private fun Drawable.toBitmap(): Bitmap {
    val w = intrinsicWidth.takeIf { it > 0 } ?: 96
    val h = intrinsicHeight.takeIf { it > 0 } ?: 96
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, w, h)
    draw(canvas)
    return bitmap
}

/** "m:ss" or "h:mm:ss" of a running timer, updated every second; null without a timer. */
@Composable
private fun chronometerText(base: Long?, countDown: Boolean): String? {
    if (base == null) return null
    var now by remember(base) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(base) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000 - (now % 1000))
        }
    }
    val seconds = (if (countDown) base - now else now - base).coerceAtLeast(0) / 1000
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
