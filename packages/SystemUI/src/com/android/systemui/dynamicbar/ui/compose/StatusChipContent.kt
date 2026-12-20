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

package com.android.systemui.dynamicbar.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.android.systemui.common.ui.compose.Icon as SysUIIcon
import com.android.systemui.dynamicbar.events.model.IslandEvent
import com.android.systemui.dynamicbar.shared.*
import com.android.systemui.statusbar.chips.ui.model.Chronometer
import com.android.systemui.statusbar.chips.ui.model.OngoingActivityChipModel
import com.android.systemui.statusbar.chips.ui.viewmodel.rememberChronometerState
import com.android.systemui.statusbar.chips.ui.viewmodel.toFormatter

/** The icon and label of a status chip (screen recording, casting, calls). */
@Composable
internal fun aospChipAccent(event: IslandEvent.AospChip): Color =
    Color(event.active.colors.background(LocalContext.current).defaultColor)

@Composable
internal fun AospChipPillIcon(event: IslandEvent.AospChip, tint: Color? = null) {
    val color = tint ?: aospChipAccent(event)
    val context = LocalContext.current
    val modifier = Modifier.size(SizeBadge)
    when (val icon = event.active.icon) {
        is OngoingActivityChipModel.ChipIcon.SingleColorIcon ->
            SysUIIcon(icon = icon.impl, tint = color, modifier = modifier)
        is OngoingActivityChipModel.ChipIcon.AppIcon ->
            Image(icon.drawable.toScaledBitmap(SizeBadge), null, modifier)
        else -> {
            val drawable =
                remember(event.active.managingPackageName) {
                    event.active.managingPackageName?.let {
                        runCatching { context.packageManager.getApplicationIcon(it) }.getOrNull()
                    }
                }
            if (drawable != null) {
                Image(drawable.toScaledBitmap(SizeBadge), null, modifier)
            } else {
                Icon(Icons.Filled.FiberManualRecord, null, tint = color, modifier = modifier)
            }
        }
    }
}

@Composable
internal fun AospChipText(
    event: IslandEvent.AospChip,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val text =
        when (val content = event.active.content) {
            is OngoingActivityChipModel.Content.Text -> content.text
            is OngoingActivityChipModel.Content.TextVariants ->
                content.textVariants.firstOrNull().orEmpty()
            is OngoingActivityChipModel.Content.Countdown -> content.secondsUntilStarted.toString()
            is OngoingActivityChipModel.Content.Timer -> {
                val state =
                    rememberChronometerState(
                        content.value,
                        content.format.toFormatter(),
                        content.timeSource,
                    )
                val value = content.value
                if (value is Chronometer.Running) {
                    LaunchedEffect(state, value) { state.run(value) }
                }
                state.currentTimeText.orEmpty()
            }
            is OngoingActivityChipModel.Content.ShortTimeDelta,
            is OngoingActivityChipModel.Content.IconOnly -> ""
        }
    if (text.isNotEmpty()) {
        Text(
            text,
            color = color,
            style = PillMono,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}
