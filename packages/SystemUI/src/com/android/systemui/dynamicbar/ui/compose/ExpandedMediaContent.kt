package com.android.systemui.dynamicbar.ui.compose

import androidx.compose.material3.TextButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.systemui.dynamicbar.events.model.IslandEvent
import com.android.systemui.dynamicbar.shared.*
import com.android.systemui.res.R

private val AlbumNameColor = Color.White
private val ArtistNameColor = Color.White.copy(alpha = 0.8f)

private fun mediaAccent(event: IslandEvent.Media): Color =
    if (event.mediaColor != 0) Color(event.mediaColor) else Color(0xFF78E696)

@Composable
private fun MediaActionButton(
    action: IslandEvent.MediaCustomAction,
    interactor: IslandActions,
) {
    IconButton(onClick = { interactor.sendCustomAction(action.action) }) {
        action.icon?.let {
            Image(it.toScaledBitmap(24.dp), action.label, Modifier.size(24.dp))
        }
    }
}

/** The expanded media card: cover, titles, position and transport controls. */
@Composable
internal fun MediaCard(
    event: IslandEvent.Media,
    interactor: IslandActions,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = interactor::collapseIsland,
) {
    val accent = mediaAccent(event)
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                onClick = {
                    interactor.openMediaApp()
                    onCollapse()
                },
                color = Color.Transparent,
                modifier = Modifier.weight(1f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    event.albumArt?.let {
                        Image(
                            bitmap = it.toScaledBitmap(56.dp),
                            contentDescription = null,
                            modifier = Modifier.size(56.dp).clip(ShapeCompact),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column {
                        Text(
                            event.track.ifEmpty { stringResource(R.string.dynamic_bar_music) },
                            color = AlbumNameColor,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            event.artist,
                            color = ArtistNameColor,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        TextButton(
            onClick = { interactor.openMediaOutputSwitcher() },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(
                event.outputDeviceName.ifEmpty { stringResource(R.string.dynamic_bar_output) },
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (event.duration > 0L) {
            var dragged by remember { mutableStateOf<Float?>(null) }
            Slider(
                value = dragged ?: event.progress.coerceIn(0f, 1f),
                onValueChange = { dragged = it },
                onValueChangeFinished = {
                    dragged?.let { interactor.seekTo((it * event.duration).toLong()) }
                    dragged = null
                },
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
            )
        }
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            event.customActions.getOrNull(0)?.let { MediaActionButton(it, interactor) }
            IconButton(onClick = { interactor.skipPrev() }) {
                Icon(Icons.Filled.SkipPrevious, stringResource(R.string.dynamic_bar_previous), tint = Color.White)
            }
            Spacer(Modifier.width(16.dp))
            Surface(
                onClick = { interactor.togglePlayPause() },
                shape = CircleShape,
                color = accent,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(
                            if (event.isPlaying) R.string.dynamic_bar_pause else R.string.dynamic_bar_play
                        ),
                        tint = Color.Black,
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            IconButton(onClick = { interactor.skipNext() }) {
                Icon(Icons.Filled.SkipNext, stringResource(R.string.dynamic_bar_next), tint = Color.White)
            }
            event.customActions.getOrNull(1)?.let { MediaActionButton(it, interactor) }
        }
    }
}

@Composable
internal fun RowScope.CompactMediaRow(
    event: IslandEvent.Media,
    interactor: IslandActions,
) {
    event.albumArt?.let {
        Image(
            bitmap = it.toScaledBitmap(SizeCompactIcon),
            null,
            modifier = Modifier.size(SizeCompactIcon).clip(ShapeCompact),
            contentScale = ContentScale.Crop,
        )
    } ?: run {
        val accent = mediaAccent(event)
        Box(
            modifier = Modifier.size(SizeCompactIcon)
                .clip(ShapeCompact)
                .background(accent.copy(alpha = AlphaIconBg)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.MusicNote, null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(
            event.track.ifEmpty { stringResource(R.string.dynamic_bar_music) },
            color = AlbumNameColor,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (event.artist.isNotEmpty())
            Text(
                event.artist,
                color = ArtistNameColor,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
    }
    Spacer(Modifier.width(SpaceMd))
    Surface(
        onClick = { interactor.togglePlayPause() },
        shape = CircleShape,
        color = ActionBg,
        modifier = Modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                null,
                tint = OnActionText,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
