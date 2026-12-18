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

package com.android.systemui.dynamicisland.ui

import android.view.View
import android.view.ViewGroup
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the island is doing, for the rest of the status bar: its icons make room for the island,
 * the way the tiles next to a tile that is pressed in Quick Settings give way and bounce back.
 */
object IslandStatusBarEffect {
    const val GONE = 0
    /** The island is in the status bar, as the small pill. */
    const val PILL = 1
    /** The card is open. */
    const val OPEN = 2

    private val _stage = MutableStateFlow(GONE)
    val stage: StateFlow<Int> = _stage

    fun setStage(stage: Int) {
        _stage.value = stage
    }
}

/**
 * Moves the icons of the status bar away from the island, one after the other, from the one that
 * is nearest to the island to the one that is furthest away, with springs that overshoot a little.
 * Going from nothing to the island, from the pill to the card and back all show it.
 */
class IslandStatusBarEffectAnimator(
    private val startSide: ViewGroup,
    private val endSide: ViewGroup,
) {
    private var stage = IslandStatusBarEffect.GONE

    fun setStage(newStage: Int) {
        if (newStage == stage) return
        val opening = newStage > stage
        stage = newStage
        val density = startSide.resources.displayMetrics.density
        val distance =
            when (newStage) {
                IslandStatusBarEffect.PILL -> 5f
                IslandStatusBarEffect.OPEN -> 12f
                else -> 0f
            } * density
        val scale =
            when (newStage) {
                IslandStatusBarEffect.PILL -> 0.97f
                IslandStatusBarEffect.OPEN -> 0.9f
                else -> 1f
            }
        val alpha = if (newStage == IslandStatusBarEffect.OPEN) 0.55f else 1f
        // The start side gives way to the left, the end side to the right
        push(startSide, -distance, scale, alpha, opening, nearestIsLast = true)
        push(endSide, distance, scale, alpha, opening, nearestIsLast = false)
    }

    private fun push(
        side: ViewGroup,
        translation: Float,
        scale: Float,
        alpha: Float,
        opening: Boolean,
        nearestIsLast: Boolean,
    ) {
        val count = side.childCount
        for (index in 0 until count) {
            val child = side.getChildAt(index)
            // The nearest icon moves first and most
            val rank = if (nearestIsLast) count - 1 - index else index
            val delay = rank * STAGGER_MS
            val share = 1f / (1f + rank * 0.25f)
            // Scale around the edge that is towards the island
            child.pivotX = if (nearestIsLast) child.width.toFloat() else 0f
            child.pivotY = child.height / 2f
            child.postDelayed(
                {
                    spring(child, DynamicAnimation.TRANSLATION_X, translation * share, opening)
                    spring(child, DynamicAnimation.SCALE_X, 1f - (1f - scale) * share, opening)
                    spring(child, DynamicAnimation.SCALE_Y, 1f - (1f - scale) * share, opening)
                    spring(child, DynamicAnimation.ALPHA, 1f - (1f - alpha) * share, opening)
                },
                delay,
            )
        }
    }

    private fun spring(view: View, property: DynamicAnimation.ViewProperty, target: Float, opening: Boolean) {
        val animation = SpringAnimation(view, property)
        animation.spring =
            SpringForce(target).apply {
                // Bouncy when it opens, a little softer on the way back
                dampingRatio =
                    if (opening) SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
                    else SpringForce.DAMPING_RATIO_LOW_BOUNCY
                stiffness = SpringForce.STIFFNESS_MEDIUM
            }
        animation.start()
    }

    private companion object {
        const val STAGGER_MS = 24L
    }
}
