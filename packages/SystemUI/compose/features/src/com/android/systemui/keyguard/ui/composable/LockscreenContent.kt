/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.keyguard.ui.composable

import com.android.systemui.cocoon.ui.CocoonLockscreen
import com.android.systemui.cocoon.domain.CocoonInteractor
import com.android.systemui.cocoon.CocoonLockscreenState
import android.view.View
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.snapshot.ObserveReads
import com.android.internal.jank.Cuj
import com.android.internal.jank.Cuj.CujType
import com.android.internal.jank.InteractionJankMonitor
import com.android.systemui.common.ui.compose.RecompositionScope
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.keyguard.domain.interactor.KeyguardClockInteractor
import com.android.systemui.keyguard.shared.model.KeyguardState
import com.android.systemui.keyguard.shared.transition.KeyguardTransitionAnimationCallback
import com.android.systemui.keyguard.ui.composable.elements.LockscreenElements
import com.android.systemui.keyguard.ui.composable.modifier.nonAuthUI
import com.android.systemui.keyguard.ui.viewmodel.LockscreenBehindScrimViewModel
import com.android.systemui.keyguard.ui.viewmodel.LockscreenContentViewModel
import com.android.systemui.keyguard.ui.viewmodel.LockscreenFrontScrimViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementContext
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys
import kotlin.math.min
import kotlinx.coroutines.flow.first
import platform.test.motion.compose.values.MotionTestValueKey
import platform.test.motion.compose.values.motionTestValues

/**
 * Renders the content of the lockscreen.
 *
 * This is separate from the [LockscreenScene] because it's meant to support usage of this UI from
 * outside the scene container framework.
 */
class LockscreenContent(
    private val viewModelFactory: LockscreenContentViewModel.Factory,
    private val lockscreenFrontScrimViewModelFactory: LockscreenFrontScrimViewModel.Factory,
    private val lockscreenBehindScrimViewModelFactory: LockscreenBehindScrimViewModel.Factory,
    private val lockscreenElements: LockscreenElements,
    private val clockInteractor: KeyguardClockInteractor,
    private val interactionJankMonitor: InteractionJankMonitor,
    private val cocoonInteractor: CocoonInteractor? = null,
    private val cocoonState: CocoonLockscreenState? = null,
) {
    @Composable
    fun ContentScope.Content(modifier: Modifier = Modifier) {
        val view = LocalView.current

        val viewModel =
            rememberViewModel("LockscreenContent-viewModel") {
                viewModelFactory.create(
                    keyguardTransitionAnimationCallback =
                        KeyguardTransitionAnimationCallbackImpl(
                            view,
                            interactionJankMonitor,
                            clockInteractor,
                        )
                )
            }

        val lockscreenFrontScrimViewModel =
            rememberViewModel("LockscreenContent-frontScrimViewModel") {
                lockscreenFrontScrimViewModelFactory.create()
            }
        val lockscreenBehindScrimViewModel =
            rememberViewModel("LockscreenContent-behindScrimViewModel") {
                lockscreenBehindScrimViewModelFactory.create()
            }

        // Alpha for the animation when transitioning from Shade scene to Lockscreen Scene and
        // ending user input, at which point the content fades in, visually completing the
        // transition.
        val contentAlphaAnimatable = remember { Animatable(1f) }
        ObserveReads {
            // Pipe the content alpha animation progress to the view model, so NSSL can fade-in the
            // stack in tandem.
            viewModel.setContentAlphaForLockscreenFadeIn(contentAlphaAnimatable.value)
        }

        RecompositionScope {
            // The `contentAlphaAnimatable` must animate from 0 -> 1 at the end of each
            // transition/end of user's gestures, iff the transition matched `shouldContentFadeIn`.
            //
            // Keep track of the last transition that required this fade-in, in order to trigger an
            // animation every time.
            var revealContentAfterTransition by remember {
                mutableStateOf<TransitionState.Transition?>(
                    value = null,
                    policy = referentialEqualityPolicy(),
                )
            }

            // Reading from layoutState.currentTransition will cause the surrounding Compose logic
            // to recompose each time a transition starts or ends. By nesting it inside a
            // ScopedRecompose, we isolate the recomposition to only the code that's inside this
            // lambda, preventing the larger compose logic from recomposing due to this state having
            // changed.
            layoutState.currentTransition
                ?.takeIf { currentTransition -> viewModel.shouldContentFadeIn(currentTransition) }
                ?.also { revealContentAfterTransition = it }

            LaunchedEffect(contentAlphaAnimatable, revealContentAfterTransition) {
                // When initially composed, either outside a transition or without the
                // shouldContentFadeIn, there's nothing to animate.
                val transitionToAwaitEnd = revealContentAfterTransition ?: return@LaunchedEffect

                // In all other cases, start transparent (the content won't be visible at the
                // beginning of such a transition)
                contentAlphaAnimatable.snapTo(0f)

                // Wait until the transition ended, was interrupted, or the user ended the gesture.
                snapshotFlow {
                        (transitionToAwaitEnd != layoutState.currentTransition) ||
                            !transitionToAwaitEnd.isUserInputOngoing
                    }
                    .first { it }

                // now fade the content in.
                contentAlphaAnimatable.animateTo(1f, tween())
            }
        }

        // Ensure clock events are connected. This is a no-op if they are already registered.
        clockInteractor.clockEventController.registerListeners()

        DisposableEffect(view) {
            val handle = clockInteractor.clockEventController.bind(view)
            onDispose { handle.dispose() }
        }

        LockscreenBehindScrim(
            lockscreenBehindScrimViewModel,
            Modifier.element(LockscreenElementKeys.BehindScrim),
        )
        // With a music card showing, its album art is the background of the whole screen.
        if (cocoonState != null) {
            val art by
                cocoonState.backdrop.collectAsStateWithLifecycle()
            val artBitmap =
                androidx.compose.runtime.remember(art) {
                    art?.toBitmap(540, 1170)
                        ?.asImageBitmap()
                }
            val artAlpha by
                androidx.compose.animation.core.animateFloatAsState(
                    if (artBitmap != null) 1f else 0f,
                    label = "cocoonBackdrop",
                )
            if (artBitmap != null || artAlpha > 0f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = artAlpha }) {
                    artBitmap?.let {
                        androidx.compose.foundation.Image(
                            bitmap = it,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // Darkens it, so that the clock and the cards stay readable
                    Box(
                        Modifier.fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.4f))
                    )
                }
            }
        }
        with(lockscreenElements) {
            LockscreenElement(
                LockscreenElementKeys.Root,
                modifier
                    .sysuiResTag("keyguard_root_view")
                    .graphicsLayer {
                        val shown = min(viewModel.alpha, contentAlphaAnimatable.value)
                        alpha = shown
                        // On waking the lock screen settles in from slightly smaller.
                        val settle = 0.96f + 0.04f * shown.coerceIn(0f, 1f)
                        scaleX = settle
                        scaleY = settle
                    }
                    .motionTestValues {
                        LockscreenElementKeys.Root.currentAlpha()?.let { alpha ->
                            alpha exportAs LockscreenContentMotionTestKeys.Alpha
                        }
                    }
                    .focusable(),
                LockscreenElementContext(nonAuthUI = Modifier.nonAuthUI(viewModel)),
            )
        }
        if (cocoonInteractor != null && cocoonState != null) {
            // Fades out and in with the rest of the lock screen, such as the shortcuts, when the
            // PIN or password screen comes and goes.
            CocoonLockscreen(
                cocoonInteractor,
                cocoonState,
                Modifier.graphicsLayer { alpha = min(viewModel.alpha, contentAlphaAnimatable.value) },
            )
        }
        LockscreenFrontScrim(lockscreenFrontScrimViewModel)
    }

    @VisibleForTesting
    object LockscreenContentMotionTestKeys {
        val Alpha = MotionTestValueKey<Float>("lockscreenContentAlpha")
    }
}

private class KeyguardTransitionAnimationCallbackImpl(
    private val view: View,
    private val interactionJankMonitor: InteractionJankMonitor,
    private val clockInteractor: KeyguardClockInteractor,
) : KeyguardTransitionAnimationCallback {

    override fun onAnimationStarted(from: KeyguardState, to: KeyguardState) {
        cujOrNull(from, to)?.let { cuj ->
            val builder =
                InteractionJankMonitor.Configuration.Builder.withView(cuj, view)
                    .setTag(clockInteractor.renderedClockId)
            interactionJankMonitor.begin(builder)
        }
    }

    override fun onAnimationEnded(from: KeyguardState, to: KeyguardState) {
        cujOrNull(from, to)?.let { cuj -> interactionJankMonitor.end(cuj) }
    }

    override fun onAnimationCanceled(from: KeyguardState, to: KeyguardState) {
        cujOrNull(from, to)?.let { cuj -> interactionJankMonitor.cancel(cuj) }
    }

    @CujType
    private fun cujOrNull(from: KeyguardState, to: KeyguardState): Int? {
        return when {
            from == KeyguardState.AOD -> Cuj.CUJ_KEYGUARD_TRANSITION_AOD_TO_LOCKSCREEN
            to == KeyguardState.AOD -> Cuj.CUJ_KEYGUARD_TRANSITION_LOCKSCREEN_TO_AOD
            to == KeyguardState.DOZING -> Cuj.CUJ_KEYGUARD_TRANSITION_LOCKSCREEN_TO_DOZING
            else -> null
        }
    }
}
