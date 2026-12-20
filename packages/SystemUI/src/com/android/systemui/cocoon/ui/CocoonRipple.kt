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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.android.systemui.cocoon.CocoonLockscreenState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Wobbles like water when Cocoon is disturbed. [side] is 0 for the pill itself, -1 and 1 for what
 * is left and right of it, which the wave reaches a moment later and pushes outwards.
 */
@Composable
fun Modifier.cocoonRipple(state: CocoonLockscreenState?, side: Int): Modifier {
    if (state == null) return this
    val wave = remember { Animatable(0f) }
    LaunchedEffect(state) {
        state.disturbances.collectLatest { lean ->
            if (side != 0) delay(70L)
            // A swipe towards one side disturbs that side more.
            val strength = if (side == 0) 1f else 1f + lean * side * 0.6f
            wave.animateTo(
                0f,
                spring(dampingRatio = 0.22f, stiffness = 350f),
                initialVelocity = 16f * strength,
            )
        }
    }
    return graphicsLayer {
        val value = wave.value
        if (side == 0) {
            scaleX = 1f + 0.07f * value
            scaleY = 1f - 0.1f * value
        } else {
            translationX = side * 8.dp.toPx() * value
            scaleX = 1f - 0.1f * value
            scaleY = 1f + 0.08f * value
        }
    }
}
