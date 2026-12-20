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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.media.controls.ui.view.MediaHost
import com.android.systemui.media.remedia.shared.flag.MediaControlsInComposeFlag
import com.android.systemui.media.remedia.ui.compose.LocalFullWidthSeekBar
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaPresentationStyle
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaCarouselVisibility
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.panels.ui.compose.LocalQsLook
import com.android.systemui.qs.panels.ui.compose.glassRim
import com.android.systemui.qs.panels.ui.compose.qsRadius
import com.android.systemui.qs.panels.ui.compose.qsShadow
import com.android.systemui.res.R

/**
 * The media player of Quick Settings as a tile of 2 x 2 cells, with the other tiles. When nothing
 * is playing it says so, so that the tile is still there to be seen and moved.
 */
@Composable
fun MediaGridTile(
    viewModelFactory: MediaViewModel.Factory,
    mediaHost: MediaHost,
    hasMedia: Boolean,
    height: Dp,
    isSingleRow: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(qsRadius(Media.DEFAULT_CORNER_RADIUS))
    Box(modifier = modifier.fillMaxWidth().height(height).qsShadow(shape).clip(shape).glassRim(shape)) {
        if (!hasMedia) {
            EmptyMediaTile()
        } else if (MediaControlsInComposeFlag.isEnabled) {
            CompositionLocalProvider(LocalFullWidthSeekBar provides true) {
            Media(
                viewModelFactory = viewModelFactory,
                presentationStyle =
                    if (isSingleRow) MediaPresentationStyle.Compact else MediaPresentationStyle.Default,
                behavior =
                    MediaUiBehavior(
                        isCarouselDismissible = false,
                        // Also a paused or resumable player, like the one of the panel
                        carouselVisibility = MediaCarouselVisibility.WhenNotEmpty,
                    ),
                onDismissed = {},
                modifier = Modifier.fillMaxSize(),
                location = Media.Location.QS,
            )
            }
        } else {
            val tint = LocalQsLook.current?.media
            AndroidView(
                modifier =
                    Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        if (tint != null) drawRect(tint, blendMode = BlendMode.Color)
                    },
                factory = {
                    mediaHost.hostView.apply {
                        // It may still be in another place: a view has one parent only
                        (parent as? ViewGroup)?.removeView(this)
                        layoutParams =
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            )
                    }
                },
                onReset = {},
            )
        }
    }
}

/**
 * What the media tile shows while nothing is playing: a player as it would look, with the audio
 * output, previous, play and pause, next, and a seek bar at the start. Nothing in it works yet, it
 * only shows what will be there.
 */
@Composable
private fun EmptyMediaTile() {
    val colors = LocalAndroidColorScheme.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dimmed = onSurface.copy(alpha = .55f)
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier =
            Modifier.fillMaxSize()
                .background(colors.surfaceEffect1)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // The cover, what is playing, and the audio output
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(onSurface.copy(alpha = .10f)),
            ) {
                androidx.compose.material3.Icon(
                    painter = painterResource(R.drawable.ic_island_play),
                    contentDescription = null,
                    tint = dimmed,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = stringResource(R.string.qs_media_tile_empty),
                    color = onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.qs_media_tile_empty_hint),
                    color = dimmed,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(36.dp).clip(CircleShape).background(onSurface.copy(alpha = .10f)),
            ) {
                androidx.compose.material3.Icon(
                    painter = painterResource(R.drawable.ic_island_output),
                    contentDescription = null,
                    tint = dimmed,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Previous, play and pause, next
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            androidx.compose.material3.Icon(
                painter = painterResource(R.drawable.ic_island_prev),
                contentDescription = null,
                tint = dimmed,
                modifier = Modifier.size(28.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(accent.copy(alpha = .35f)),
            ) {
                androidx.compose.material3.Icon(
                    painter = painterResource(R.drawable.ic_island_play),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(30.dp),
                )
            }
            androidx.compose.material3.Icon(
                painter = painterResource(R.drawable.ic_island_next),
                contentDescription = null,
                tint = dimmed,
                modifier = Modifier.size(28.dp),
            )
        }

        // The seek bar, at the start, as thick as the one of the real player in the tile
        Column {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(onSurface.copy(alpha = .18f))
            ) {
                Box(
                    Modifier.size(width = 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Text("0:00", color = dimmed, style = MaterialTheme.typography.labelSmall)
                Text("0:00", color = dimmed, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
