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

package com.android.systemui.cocoon.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.SideEffect
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.systemui.cocoon.CocoonLockscreenState
import com.android.systemui.cocoon.domain.CocoonInteractor
import com.android.systemui.cocoon.events.model.CocoonEvent
import com.android.systemui.res.R
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.asin
import kotlin.math.ceil
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PillHeight = 56.dp
private val PillMaxWidth = 280.dp
/** Room for the shortcut on each side of the pill. */
private val ShortcutSpace = 98.dp
private val BlurRoom = 14.dp
private val CardShape: RoundedCornerShape
    @Composable get() = RoundedCornerShape(dimensionResource(R.dimen.graphium_ls_radius_large))
// The colors are the system theme's: light or dark, and tinted after the wallpaper.
private val CardColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
private val TextColor: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val SubtleTextColor: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
/** Every card of the stack is this high. */
private val CardHeight = 64.dp
/** How far a card lies over the one below. */
private val CardOverlap = 10.dp
/** How much narrower each card is than the one above. */
private val CardStep = 20.dp
/** How much of a card shows beneath the one over it, at the end of a long stack. */
private val CardPeek = 44.dp
/** At the end of a long stack this many cards lie over each other. */
private const val TUCKED = 3
/** With this many cards or fewer the stack is flat: no overlap and no narrowing. */
private const val TUCK_FROM = 6
private val CardGap = 3.dp
/** How much of the screen, from the bottom, the stack may take. */
private const val STACK_HEIGHT = 0.93f
/** How far a finger has to move for the stack to open or close. */
private val SnapDistance = 60.dp
/** How far a finger moves up to draw the only item's card out of the pill. */
private val PullDistance = 220.dp

/**
 * Cocoon: a pill between the lock screen shortcuts. Swipe sideways for the other items; swipe up
 * and they come out of the pill one after the other as cards; tap for the card of the current one.
 */
@Composable
fun CocoonLockscreen(
    interactor: CocoonInteractor,
    state: CocoonLockscreenState,
    modifier: Modifier = Modifier,
) {
    val enabled by state.enabled.collectAsStateWithLifecycle()
    val options by state.options.collectAsStateWithLifecycle()
    val uiState by interactor.uiState.collectAsStateWithLifecycle()
    val onKeyguard by interactor.isOnKeyguard.collectAsStateWithLifecycle()
    val dozing by interactor.isDozing.collectAsStateWithLifecycle()
    val bouncer by interactor.isBouncerShowing.collectAsStateWithLifecycle()
    val screenOffs by state.screenOffs.collectAsStateWithLifecycle()
    // Items swiped away that their app keeps posting, such as a running timer.
    var removed by remember { mutableStateOf(emptySet<String>()) }
    val items =
        remember(uiState.events, removed) {
            cocoonItems(uiState.events).filterNot { it.id in removed }
        }

    var currentId by remember { mutableStateOf(state.savedCurrentId) }
    var lastIndex by remember { mutableIntStateOf(state.savedLastIndex) }
    var cardId by remember { mutableStateOf(state.savedCardId) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val open = remember { Animatable(state.savedOpen) }
    val grow = remember { Animatable(0f) }
    val swipe = remember { Animatable(0f) }
    suspend fun reset() {
        cardId = null
        open.snapTo(0f)
        swipe.snapTo(0f)
        state.forgetView()
    }

    // Whether a finger is drawing the only item's card out of the pill.
    var pulling by remember { mutableStateOf(false) }
    // The PIN or password screen is see-through, so the cards go back into the pill at once.
    LaunchedEffect(bouncer) {
        if (!bouncer) return@LaunchedEffect
        coroutineScope {
            launch { open.animateTo(0f, tween(160)) }
            launch { swipe.animateTo(0f, tween(160)) }
            if (cardId != null) {
                launch { grow.animateTo(0f, tween(160)) }
            }
        }
        cardId = null
        pulling = false
    }
    val visible = enabled && onKeyguard && !dozing && items.isNotEmpty()
    // What is open is remembered, also if the lock screen is rebuilt behind the PIN screen.
    SideEffect {
        state.savedCardId = cardId
        state.savedOpen = open.value
        state.savedCurrentId = currentId
        state.savedLastIndex = lastIndex
    }
    // The lock screen starts with everything in the pill after the screen went off.
    LaunchedEffect(screenOffs) {
        if (screenOffs != state.handledScreenOffs) {
            state.handledScreenOffs = screenOffs
            reset()
        }
    }
    LaunchedEffect(onKeyguard) {
        if (!onKeyguard) {
            removed = emptySet()
            reset()
        }
    }
    LaunchedEffect(visible) {
        state.showing.value = visible
        while (visible) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    // Something new dropping into the pill disturbs the water.
    var known by remember { mutableStateOf<Set<String>?>(null) }
    val ids = items.flatMap { item -> item.events.map { it.id } }.toSet()
    LaunchedEffect(ids) {
        val before = known
        if (visible && before != null && (ids - before).isNotEmpty()) state.disturb()
        known = ids
    }
    val card = items.firstOrNull { it.id == cardId }
    LaunchedEffect(card?.id) {
        if (pulling) return@LaunchedEffect
        grow.snapTo(0f)
        if (card != null) {
            grow.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    LaunchedEffect(open.value, card == null, visible) {
        if (!visible) {
            state.cardsTop.value = Float.MAX_VALUE
            state.backdrop.value = null
        }
        state.cardsOpen.value = visible && (card != null || open.value > 0f)
    }
    if (!visible) return

    // The item whose card is out is not in the pill as well.
    val pillItems = items.filter { it.id != card?.id }
    val found = pillItems.indexOfFirst { it.id == currentId }
    val index =
        if (found >= 0) found else lastIndex.coerceIn(0, (pillItems.size - 1).coerceAtLeast(0))

    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    // With animations removed or battery saver on, the drop gives way to a plain slide.
    val still =
        options.animation == CocoonLockscreenState.ANIMATION_NONE ||
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
    val liquid =
        !still &&
            options.animation == CocoonLockscreenState.ANIMATION_DROP &&
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
    fun tick() {
        if (options.haptics) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }
    suspend fun settle(value: Animatable<Float, AnimationVector1D>, target: Float) {
        if (still) value.animateTo(target, tween(120))
        else value.animateTo(target, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
    }
    fun step() {
        if (options.haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    val detached by remember { derivedStateOf { abs(swipe.value) > 0.5f } }
    LaunchedEffect(detached) { if (detached) step() }
    fun closeAll() {
        cardId = null
        scope.launch { settle(open, 0f) }
    }
    // Everything that is out goes back into the pill, the card first shrinking into it.
    fun collapse() {
        scope.launch {
            if (cardId != null) {
                settle(grow, 0f)
                cardId = null
                pulling = false
            }
            settle(open, 0f)
        }
    }
    fun remove(item: CocoonItem) {
        tick()
        item.events.forEach { interactor.dismissEvent(it) }
        // A new notification of the same app must still show.
        if (item.first !is CocoonEvent.Notification) removed = removed + item.id
        if (cardId == item.id) cardId = null
    }

    val bottom = dimensionResource(R.dimen.keyguard_affordance_vertical_offset)
    // Centered on the shortcuts, which are 48dp high.
    val pillBottom = bottom - (PillHeight - 48.dp) / 2
    val density = LocalDensity.current
    val own = Modifier.ownTouches(interactor)

    CompositionLocalProvider(LocalCocoonTap provides ::tick) {
        BoxWithConstraints(
            modifier
                .fillMaxSize()
        ) {
            val pillWidth = minOf(PillMaxWidth, maxWidth - ShortcutSpace * 2)
            val pillPixels = with(density) { pillWidth.toPx() }
            val pillHeightPixels = with(density) { PillHeight.toPx() }
            val fullWidth = minOf(420.dp, maxWidth - 24.dp)

            // The cards of the stack, from the current item on, as many as have room.
            // The window of cards from the current one on: no going round, scrolling stops at the ends
            val ordered = items.drop(index)
            val room = maxHeight * STACK_HEIGHT - pillBottom - PillHeight
            val fitFlat = ((room + CardGap) / (CardHeight + CardGap)).toInt().coerceAtLeast(1)
            // Only a long stack has its last cards lie over each other
            val tuckWanted = items.size > TUCK_FROM && items.size > TUCKED
            val tuckBase by animateFloatAsState(if (tuckWanted) 1f else 0f, label = "cocoonTuck")
            // The last cards lie over each other, so a few more fit than if all were laid out flat
            val fit =
                if (tuckWanted && items.size > fitFlat) {
                    (((room - CardHeight - CardPeek * (TUCKED - 1) + CardGap) / (CardHeight + CardGap))
                        .toInt() + TUCKED).coerceAtLeast(fitFlat)
                } else {
                    fitFlat
                }
            val shown = ordered.take(fit)
            val hidden = ordered.drop(shown.size)
            val travel = with(density) { ((CardHeight + CardGap) * shown.size).toPx() }
            // How many cards have come out of the pill, the fraction being the one on its way.
            val out = if (card == null) open.value * shown.size else 0f
            // Fully out, with more than a few cards: the last ones lie over each other
            val tucked = tuckWanted && shown.size > TUCKED
            // How much the last cards lie over each other and narrow: it comes in as the cards
            // come out of the pill and goes as they go back, and comes and goes with the count
            val tuck = tuckBase * (out / shown.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            val finalExtent =
                if (tucked) {
                    (CardHeight + CardGap) * (shown.size - TUCKED) + CardHeight + CardPeek * (TUCKED - 1)
                } else {
                    (CardHeight + CardGap) * shown.size
                }
            val extent = minOf((CardHeight + CardGap) * out, finalExtent)

            // The clock makes only as much room as the cards take, and comes back as they go.
            var cardHeight by remember { mutableStateOf(0.dp) }
            val reach =
                when {
                    card != null -> pillBottom + (cardHeight + PillHeight + CardGap) * grow.value
                    out > 0f -> pillBottom + PillHeight + CardGap + extent
                    else -> 0.dp
                }
            // The clock is told where the top card is, and shrinks only as far as that needs.
            val cardsTop = with(density) { (maxHeight - reach).toPx() }
            SideEffect { state.cardsTop.value = if (reach > 0.dp) cardsTop else Float.MAX_VALUE }

            // A music card showing, in the stack or open: its album art is the screen's background
            val mediaShown =
                (card?.let { listOf(it) } ?: if (out > 0f) shown else emptyList())
                    .map { it.first }
                    .filterIsInstance<CocoonEvent.Media>()
                    .firstOrNull()
            SideEffect { state.backdrop.value = mediaShown?.albumArt }

            val cardsOut = ceil(out).toInt()
            var cardsBefore by remember { mutableIntStateOf(0) }
            LaunchedEffect(cardsOut) {
                if (cardsOut != cardsBefore) step()
                cardsBefore = cardsOut
            }

            // A tap outside the cards closes them.
            if (card != null || open.value > 0.5f) {
                Box(
                    Modifier.fillMaxSize()
                        .then(own)
                        .pullDownToCollapse { collapse() }
                        .pointerInput(Unit) { detectTapGestures { closeAll() } }
                )
            }

            // The gestures read what is current when they happen.
            val latest by rememberUpdatedState(pillItems)
            val currentIndex by rememberUpdatedState(index)
            val latestTravel by rememberUpdatedState(travel)
            val latestCard by rememberUpdatedState(card != null)
            val latestItems by rememberUpdatedState(items)
            val pullDistance = with(density) { PullDistance.toPx() }

            // The pill has the next item while cards are out, and says what did not fit.
            val behind =
                when {
                    card != null -> pillItems.getOrNull(index)
                    out > 0f -> ordered.getOrNull(ceil(out).toInt())
                    else -> items.getOrNull(index)
                }
            val more = out > shown.size - 1 && hidden.isNotEmpty()

            // The pill's box stays even when empty: removing it would cancel the swipe that emptied it.
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = pillBottom - BlurRoom)
                    .size(pillWidth + BlurRoom * 2, PillHeight + BlurRoom * 2)
                    .cocoonRipple(state, 0)
                    .then(own)
                    .pointerInput(pillPixels) {
                        var across = 0f
                        var up = 0f
                        var from = 0f
                        var grownFrom = 0f
                        var axis = 0
                        detectDragGestures(
                            onDragStart = {
                                across = 0f
                                up = 0f
                                axis = 0
                                from = if (latestCard) 0f else open.value
                                grownFrom = if (latestCard) grow.value else 0f
                            },
                            onDragEnd = {
                                if (axis == 1) {
                                    val step = if (swipe.value < 0f) 1 else -1
                                    val target = currentIndex + step
                                    state.disturb(-step.toFloat())
                                    scope.launch {
                                        val next = latest.getOrNull(target)
                                        if (abs(swipe.value) > 0.25f && next != null) {
                                            settle(swipe, if (step > 0) -1f else 1f)
                                            tick()
                                            lastIndex = target
                                            currentId = next.id
                                            swipe.snapTo(0f)
                                        } else {
                                            settle(swipe, 0f)
                                        }
                                    }
                                } else if (axis == 2 && pulling) {
                                    val far = SnapDistance.toPx()
                                    val target =
                                        when {
                                            up > far -> 1f
                                            up < -far -> 0f
                                            else -> if (grownFrom > 0.5f) 1f else 0f
                                        }
                                    if (target != grownFrom) {
                                        tick()
                                        state.disturb()
                                    }
                                    scope.launch {
                                        settle(grow, target)
                                        if (target == 0f) cardId = null
                                        pulling = false
                                    }
                                } else if (axis == 2) {
                                    val far = SnapDistance.toPx()
                                    val target =
                                        when {
                                            up > far -> 1f
                                            up < -far -> 0f
                                            else -> if (from > 0.5f) 1f else 0f
                                        }
                                    if (target != from) {
                                        tick()
                                        state.disturb()
                                    }
                                    scope.launch { settle(open, target) }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    settle(swipe, 0f)
                                    settle(open, from)
                                }
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                across += amount.x
                                up -= amount.y
                                if (axis == 0) {
                                    axis = if (abs(across) > abs(up) && from == 0f) 1 else 2
                                }
                                if (axis == 1) {
                                    var value = (across / pillPixels).coerceIn(-1f, 1f)
                                    // Nothing on that side: the pill only gives a little.
                                    val target = currentIndex + if (value < 0f) 1 else -1
                                    if (target !in latest.indices) value *= 0.15f
                                    scope.launch { swipe.snapTo(value) }
                                } else if (latestItems.size == 1) {
                                    // With one item the pill itself turns into its card.
                                    pulling = true
                                    cardId = latestItems.first().id
                                    scope.launch {
                                        grow.snapTo((grownFrom + up / pullDistance).coerceIn(0f, 1f))
                                    }
                                } else {
                                    cardId = null
                                    scope.launch {
                                        open.snapTo((from + up / latestTravel).coerceIn(0f, 1f))
                                    }
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTapGestures {
                            if (open.value > 0f) {
                                closeAll()
                                return@detectTapGestures
                            }
                            latest.getOrNull(currentIndex)?.let {
                                tick()
                                state.disturb()
                                cardId = it.id
                                scope.launch { open.snapTo(0f) }
                            }
                        }
                    }
            ) {
                val progress = swipe.value
                val amount = abs(progress)
                val (old, new) = drops(progress)
                if (behind != null || more) {
                    LiquidPill(progress, liquid, BlurRoom, CardColor, Modifier.fillMaxSize())
                }
                val content =
                    if (more) {
                        val names =
                            hidden.map { cocoonContent(it, interactor, now).title }.distinct()
                        CocoonContent(
                            null,
                            "${hidden.size} more",
                            "from ${names.take(2).joinToString(" and ")}",
                        )
                    } else {
                        behind?.let { cocoonContent(it, interactor, now) }
                    }
                if (content != null) {
                    PillContent(
                        content,
                        pillWidth,
                        Modifier.align(Alignment.Center)
                            .offset(x = pillWidth * (old.center - 0.5f))
                            .alpha((1f - amount * 2.5f).coerceIn(0f, 1f)),
                    )
                }
                val next = pillItems.getOrNull(index + if (progress < 0f) 1 else -1)
                if (new != null && next != null) {
                    PillContent(
                        cocoonContent(next, interactor, now),
                        pillWidth,
                        Modifier.align(Alignment.Center)
                            .offset(x = pillWidth * (new.center - 0.5f))
                            .alpha((amount * 2.5f - 1.5f).coerceIn(0f, 1f)),
                    )
                }
            }
            if (options.curves && out == 0f) {
                SideCurves(
                    left = index > 0,
                    right = index < pillItems.lastIndex,
                    pillWidth = pillWidth,
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = pillBottom - CurveGap * 2)
                            .size(pillWidth + CurveGap * 4, PillHeight + CurveGap * 4),
                )
            }

            // Pulling through a stack that has more cards than fit
            var scrollAcc by remember { mutableFloatStateOf(0f) }
            // The first card of the window can go on until the last card is out and the pill is empty
            val lastStart = (items.size - shown.size).coerceAtLeast(0)
            fun moveBy(step: Int) {
                val target = (currentIndex + step).coerceIn(0, lastStart)
                if (target == currentIndex || latest.getOrNull(target) == null) return
                tick()
                lastIndex = target
                currentId = latest[target].id
            }

            if (out > 0f) {
                // Drawn after the pill, so that a card starts out as the pill and rises from it.
                var below = 0.dp
                var prevPlace = 0.dp
                val places = arrayOfNulls<Dp>(shown.size)
                val firstTucked = shown.size - TUCKED
                for (row in shown.indices.reversed()) {
                    // The cards come out from the one next to the pill up, so that the stack only ever grows
                    // upwards and never reaches higher than it will end up
                    val part = (out - (shown.size - 1 - row)).coerceIn(0f, 1f)
                    if (part == 0f) continue
                    val lift = PillHeight + CardGap
                    val place =
                        when {
                            below == 0.dp -> lift * part
                            // The last cards lie nearer each other the more the effect is in
                            tucked && row >= firstTucked ->
                                prevPlace + lerp(CardHeight + CardGap, CardPeek, tuck)
                            else -> maxOf(lift, below)
                        }
                    prevPlace = place
                    places[row] = place
                    below = place + lerp(PillHeight, CardHeight, part) + lerp(-CardOverlap, CardGap, part)
                }
                shown.forEachIndexed { row, item ->
                    val place = places[row] ?: return@forEachIndexed
                    // The cards come out from the one next to the pill up, so that the stack only ever grows
                    // upwards and never reaches higher than it will end up
                    val part = (out - (shown.size - 1 - row)).coerceIn(0f, 1f)
                    key(item.id) {
                        StackCard(
                            content = cocoonContent(item, interactor, now),
                            contentAlpha = part,
                            // The ones lying behind another show their lower part, which is out
                            behind = tucked && row > firstTucked && tuck > 0.5f,
                            modifier =
                                Modifier.align(Alignment.BottomCenter)
                                    .zIndex((shown.size - row).toFloat())
                                    .padding(bottom = pillBottom)
                                    .offset(y = -place)
                                    .size(
                                        lerp(
                                            pillWidth,
                                            // Only the cards lying over each other get narrower
                                            if (tucked && row > firstTucked) {
                                                fullWidth - CardStep * (row - firstTucked) * tuck
                                            } else {
                                                fullWidth
                                            },
                                            part,
                                        ),
                                        lerp(PillHeight, CardHeight, part),
                                    )
                                    .then(own),
                            onRemove = { remove(item) },
                            onPull = { down ->
                                val stepPixels = with(density) { 56.dp.toPx() }
                                if (lastStart > 0 && (down < 0f || currentIndex > 0)) {
                                    // More cards than fit. Dragging up brings out the next card,
                                    // until the pill is empty; dragging down goes back, until the
                                    // first card is at the top again.
                                    scrollAcc -= down
                                    if (scrollAcc >= stepPixels) {
                                        scrollAcc = 0f
                                        moveBy(1)
                                    } else if (scrollAcc <= -stepPixels) {
                                        scrollAcc = 0f
                                        moveBy(-1)
                                    }
                                } else if (down > 0f) {
                                    // At the top, dragging down puts all the cards into the pill
                                    scope.launch {
                                        open.snapTo((open.value - down / latestTravel).coerceIn(0f, 1f))
                                    }
                                }
                            },
                            onPullEnd = { down ->
                                val far = with(density) { SnapDistance.toPx() }
                                scrollAcc = 0f
                                scope.launch { settle(open, if (currentIndex == 0 && down > far) 0f else 1f) }
                            },
                            onClick = {
                                tick()
                                cardId = item.id
                                scope.launch { open.snapTo(0f) }
                            },
                        )
                    }
                }
            }

            if (card != null) {
                val value = grow.value
                // The card is wider than the pill, so it would cover the shortcuts beside it: it
                // stands above their line, over the pill's place when nothing is left behind.
                val aboveShortcuts = (PillHeight - 48.dp) / 2 + 48.dp + CardGap
                val lift = if (pillItems.isEmpty()) aboveShortcuts else PillHeight + CardGap
                key(card.id) {
                    Box(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = pillBottom)
                            .offset(y = -lift * value)
                            .width(fullWidth)
                            .heightIn(max = room - CardGap)
                            .onSizeChanged { cardHeight = with(density) { it.height.toDp() } }
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                val narrow = pillPixels / size.width.coerceAtLeast(1f)
                                scaleX = narrow + (1f - narrow) * value
                                // It starts as tall as the pill is, not smaller or taller.
                                val flat = (pillHeightPixels / size.height.coerceAtLeast(1f)).coerceAtMost(1f)
                                scaleY = flat + (1f - flat) * value
                            }
                            .then(own)
                            .pullDownToCollapse { collapse() }
                            .swipeToRemove { remove(card) }
                            .clip(CardShape)
                            .background(CardColor)
                            .pointerInput(Unit) { detectTapGestures {} }
                            .verticalScroll(rememberScrollState())
                    ) {
                        FullCard(card, interactor, now)
                    }
                }
            }
        }
    }
}

/**
 * Pulling down puts the cards back into the pill. It is not a pull on the notification shade, so
 * the touch is taken before the shade or a scrolling card can see it.
 */
@Composable
private fun Modifier.pullDownToCollapse(onCollapse: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onCollapse)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var dx = 0f
            var dy = 0f
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUp()) break
                val moved = change.positionChange()
                dx += moved.x
                dy += moved.y
                if (!claimed) {
                    val far = abs(dx) > slop || abs(dy) > slop
                    // Only a pull that is mostly downward is ours.
                    if (far && !(dy > 0f && abs(dy) > abs(dx))) break
                    claimed = far
                }
                if (claimed) change.consume()
            }
            if (claimed && dy > slop * 3) latest()
        }
    }
}

/** Cocoon's touches are its own: not a swipe to unlock, and not an accidental one. */
@Composable
private fun Modifier.ownTouches(interactor: CocoonInteractor): Modifier {
    val view = LocalView.current
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            interactor.ignoreTouchForFalsing()
            view.parent?.requestDisallowInterceptTouchEvent(true)
        }
    }
}

/** A sideways swipe takes the card away. */
@Composable
private fun Modifier.swipeToRemove(onRemove: () -> Unit): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val remove by rememberUpdatedState(onRemove)
    return graphicsLayer {
            translationX = offset.value
            alpha = 1f - (abs(offset.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
        .pointerInput(Unit) {
            var moved = 0f
            detectHorizontalDragGestures(
                onDragStart = { moved = 0f },
                onDragCancel = { scope.launch { offset.animateTo(0f) } },
                onDragEnd = {
                    scope.launch {
                        if (abs(moved) > size.width * 0.35f) {
                            offset.animateTo(if (moved > 0f) size.width * 1f else -size.width * 1f)
                            remove()
                        } else {
                            offset.animateTo(0f)
                        }
                    }
                },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    moved += amount
                    scope.launch { offset.snapTo(moved) }
                },
            )
        }
}

private val CurveGap = 6.dp

/** The vibration for a tap on something inside a card. */
private val LocalCocoonTap = staticCompositionLocalOf<() -> Unit> { {} }

/** A curve hugging the pill's end on each side that has another item. */
@Composable
private fun SideCurves(left: Boolean, right: Boolean, pillWidth: Dp, modifier: Modifier) {
    // Drawn straight on the wallpaper, so in the accent color.
    val color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
    Canvas(modifier) {
        val stroke = Stroke(width = 3.3.dp.toPx(), cap = StrokeCap.Round)
        // The circle of the pill's end, a little larger.
        val radius = PillHeight.toPx() / 2f + CurveGap.toPx()
        val arc = Size(radius * 2f, radius * 2f)
        val edge = (size.width - pillWidth.toPx()) / 2f
        val half = PillHeight.toPx() / 2f
        // The angle at which the arc is 44% as high as the pill
        val sweep = Math.toDegrees(2.0 * asin(half * 0.44 / radius)).toFloat()
        val top = size.height / 2f - radius
        if (left) {
            drawArc(color, 180f - sweep / 2f, sweep, false, Offset(edge + half - radius, top), arc, style = stroke)
        }
        if (right) {
            drawArc(
                color,
                -sweep / 2f,
                sweep,
                false,
                Offset(size.width - edge - half - radius, top),
                arc,
                style = stroke,
            )
        }
    }
}

@Composable
private fun EventIcon(drawable: Drawable?, size: Dp) {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = remember(drawable, pixels) { drawable?.toBitmap(pixels, pixels)?.asImageBitmap() }
    if (bitmap != null) {
        Image(bitmap, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Titles(
    content: CocoonContent,
    modifier: Modifier = Modifier,
    showTime: Boolean = false,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                content.title,
                color = TextColor,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showTime && content.time.isNotEmpty()) {
                Text(
                    content.time,
                    color = SubtleTextColor,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (content.subtitle.isNotEmpty()) {
            Text(
                content.subtitle,
                color = SubtleTextColor,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActionButton(action: CocoonAction) {
    val tap = LocalCocoonTap.current
    val run = {
        tap()
        action.run()
    }
    if (action.icon != null) {
        IconButton(onClick = run, modifier = Modifier.size(40.dp)) {
            Icon(action.icon, action.label, tint = MaterialTheme.colorScheme.primary)
        }
    } else {
        TextButton(onClick = run) { Text(action.label, maxLines = 1) }
    }
}

/** What the pill shows: the icon, two lines and the button used most. */
@Composable
private fun PillContent(content: CocoonContent, width: Dp, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.width(width).height(PillHeight).padding(horizontal = 10.dp),
    ) {
        EventIcon(content.icon, 36.dp)
        Spacer(Modifier.width(10.dp))
        Titles(content, Modifier.weight(1f))
        // Of three media buttons the middle one, play or pause, is the one for the pill.
        val main = content.actions.getOrNull(if (content.actions.size == 3) 1 else 0)
        if (main?.icon != null) ActionButton(main)
    }
}

/** A card of the stack. Swipe it sideways to remove it, or down to close the stack. */
@Composable
private fun StackCard(
    content: CocoonContent,
    contentAlpha: Float,
    behind: Boolean,
    modifier: Modifier,
    onRemove: () -> Unit,
    onPull: (Float) -> Unit,
    onPullEnd: (Float) -> Unit,
    onClick: () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val remove by rememberUpdatedState(onRemove)
    val pull by rememberUpdatedState(onPull)
    val pullEnd by rememberUpdatedState(onPullEnd)
    val click by rememberUpdatedState(onClick)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .graphicsLayer {
                    translationX = offset.value
                    alpha = 1f - (abs(offset.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
                .pointerInput(Unit) {
                    var across = 0f
                    var down = 0f
                    var axis = 0
                    detectDragGestures(
                        onDragStart = {
                            across = 0f
                            down = 0f
                            axis = 0
                        },
                        onDragCancel = {
                            pullEnd(0f)
                            scope.launch { offset.animateTo(0f) }
                        },
                        onDragEnd = {
                            if (axis == 2) pullEnd(down)
                            scope.launch {
                                if (axis == 1 && abs(across) > size.width * 0.35f) {
                                    offset.animateTo(
                                        if (across > 0f) size.width * 1f else -size.width * 1f
                                    )
                                    remove()
                                } else {
                                    offset.animateTo(0f)
                                }
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            across += amount.x
                            down += amount.y
                            if (axis == 0) axis = if (abs(across) > abs(down)) 1 else 2
                            if (axis == 1) scope.launch { offset.snapTo(across) }
                            else pull(amount.y)
                        },
                    )
                }
                .clip(CardShape)
                .background(CardColor)
                .clickable { click() }
                .padding(horizontal = 12.dp),
    ) {
        Row(
            Modifier.weight(1f)
                .alpha(contentAlpha)
                .then(if (behind) Modifier.fillMaxHeight().padding(bottom = 4.dp) else Modifier),
            verticalAlignment = if (behind) Alignment.Bottom else Alignment.CenterVertically,
        ) {
            EventIcon(content.icon, 36.dp)
            Spacer(Modifier.width(10.dp))
            Titles(content, Modifier.weight(1f), showTime = true)
            // Only buttons with an icon fit here; the rest are on the card a tap opens.
            content.actions.filter { it.icon != null }.forEach { ActionButton(it) }
        }
    }
}

/** One item in full. */
@Composable
private fun FullCard(item: CocoonItem, interactor: CocoonInteractor, now: Long) {
    val content = cocoonContent(item, interactor, now)
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        val event = item.first
        // A single notification needs no heading: its row says who and what.
        val alone = event is CocoonEvent.Notification && item.events.size == 1
        if (!alone) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (event is CocoonEvent.Notification) {
                    EventIcon(event.appIcon, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Titles(
                        CocoonContent(null, event.appName, "${item.events.size} notifications"),
                        Modifier.weight(1f),
                    )
                } else {
                    EventIcon(content.icon, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Titles(content, Modifier.weight(1f))
                }
            }
        }
        if (event is CocoonEvent.Notification) {
            item.events.filterIsInstance<CocoonEvent.Notification>().forEach { notification ->
                key(notification.id) { NotificationRow(notification, interactor, now, alone) }
            }
        }
        if (event is CocoonEvent.Media && event.duration > 0L) {
            WaveSeekBar(
                progress = event.progress.coerceIn(0f, 1f),
                playing = event.isPlaying,
                onSeek = { interactor.seekTo((it * event.duration).toLong()) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        if (event is CocoonEvent.Torch && event.supportsLevel) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                listOf(25, 50, 100).forEach { percent ->
                    TextButton(
                        onClick = {
                            interactor.setTorchLevel((event.maxLevel * percent / 100).coerceAtLeast(1))
                        }
                    ) {
                        Text("$percent%")
                    }
                }
            }
        }
        if (content.actions.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                content.actions.forEach { ActionButton(it) }
            }
        }
    }
}

/** A notification: one line of it until it is tapped, then all of it; a second tap opens it. */
@Composable
private fun NotificationRow(
    notification: CocoonEvent.Notification,
    interactor: CocoonInteractor,
    now: Long,
    startExpanded: Boolean,
) {
    var expanded by remember { mutableStateOf(startExpanded) }
    val tap = LocalCocoonTap.current
    val rowColor = TextColor.copy(alpha = 0.08f)
    // A card of its own holds the notification directly: no row with its own background inside.
    // Only a notification among others (not used now) keeps the row look.
    val tapped = {
        tap()
        if (expanded) interactor.launchNotificationDismissingKeyguard(notification)
        else expanded = true
    }
    val modifier =
        if (startExpanded) {
            Modifier.fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { tapped() }
                .animateContentSize()
        } else {
            Modifier.fillMaxWidth()
                .padding(top = dimensionResource(R.dimen.graphium_ls_gap))
                .swipeToRemove {
                    tap()
                    interactor.dismissEvent(notification)
                }
                .clip(RoundedCornerShape(dimensionResource(R.dimen.graphium_ls_radius_small)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { tapped() }
                .background(rowColor)
                .animateContentSize()
                .padding(12.dp)
        }
    Column(
        modifier
    ) {
        Row(verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically) {
            EventIcon(notification.senderIcon ?: notification.appIcon, 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        notification.senderName ?: notification.title ?: notification.appName,
                        color = TextColor,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        arrived(notification, now),
                        color = SubtleTextColor,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                notification.text?.let {
                    Text(
                        it,
                        color = SubtleTextColor,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (expanded) 8 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (expanded && notification.actions.isNotEmpty()) {
            Row {
                notification.actions.take(3).forEach { action ->
                    TextButton(
                        onClick = {
                            action.action.actionIntent?.let {
                                interactor.runAction(it, allowedWhileLocked = false)
                            }
                        }
                    ) {
                        Text(action.label.toString(), maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * The song's position as a wave: the played part waves while the music plays, the rest is a flat
 * line. Tap or drag to seek.
 */
@Composable
private fun WaveSeekBar(
    progress: Float,
    playing: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    val track = TextColor.copy(alpha = 0.25f)
    var dragging by remember { mutableStateOf<Float?>(null) }
    var phase by remember { mutableStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            phase = (phase + (now - last) / 1_000_000_000f * 6f) % (2f * Math.PI.toFloat())
            last = now
        }
    }
    val shown = dragging ?: progress
    Canvas(
        modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragging?.let(onSeek)
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                ) { change, _ ->
                    change.consume()
                    dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            }
    ) {
        val stroke = 4.dp.toPx()
        val mid = size.height / 2f
        val x = size.width * shown
        val amplitude = if (playing || dragging != null) 4.dp.toPx() else 0f
        val length = 24.dp.toPx()
        val path = androidx.compose.ui.graphics.Path()
        var at = 0f
        path.moveTo(0f, mid)
        while (at <= x) {
            path.lineTo(at, mid + amplitude * sin(at / length * 2f * Math.PI.toFloat() - phase))
            at += 2.dp.toPx()
        }
        drawLine(track, Offset(x, mid), Offset(size.width, mid), stroke, StrokeCap.Round)
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        drawCircle(color, 7.dp.toPx(), Offset(x, mid))
    }
}
