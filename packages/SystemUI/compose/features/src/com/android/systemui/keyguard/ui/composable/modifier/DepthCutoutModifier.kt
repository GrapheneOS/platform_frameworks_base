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

package com.android.systemui.keyguard.ui.composable.modifier

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Removes the pixels of the content that fall on [mask], which covers the screen the way the
 * wallpaper does (scaled to fill it and centered). The wallpaper then shows through there.
 */
@Composable
fun Modifier.depthCutout(mask: ImageBitmap?): Modifier {
    val screen = LocalView.current.rootView
    var position by remember { mutableStateOf(Offset.Zero) }
    if (mask == null) return this
    return onGloballyPositioned { position = it.positionInRoot() }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val scale =
                max(screen.width / mask.width.toFloat(), screen.height / mask.height.toFloat())
            val width = (mask.width * scale).roundToInt()
            val height = (mask.height * scale).roundToInt()
            drawImage(
                mask,
                dstOffset =
                    IntOffset(
                        ((screen.width - width) / 2 - position.x).roundToInt(),
                        ((screen.height - height) / 2 - position.y).roundToInt(),
                    ),
                dstSize = IntSize(width, height),
                blendMode = BlendMode.DstOut,
            )
        }
}
