/*
 * Copyright 2025-2026 AxionOS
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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.systemui.dynamicbar.events.model.IslandEvent
import com.android.systemui.dynamicbar.shared.IslandActions
import com.android.systemui.dynamicbar.shared.*
import com.android.systemui.res.R

@Composable
internal fun ClipboardExpanded(event: IslandEvent.Clipboard, interactor: IslandActions) {
    ExpandedCardLayout(
        accentColor = IslandTone.ACCENT.tint,
        icon = {
            Icon(Icons.Filled.ContentCopy, null, tint = IslandTone.ACCENT.tint, modifier = Modifier.size(16.dp))
        },
        title = {
            Text(
                stringResource(if (event.isImage) R.string.dynamic_bar_image_copied else R.string.dynamic_bar_copied),
                color = OnCardText,
                style = MaterialTheme.typography.titleSmall,
            )
        },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(SpaceXs)) {
                if (event.items.isNotEmpty()) {
                    ActionIconButton(
                        icon = Icons.Filled.DeleteSweep,
                        tint = OnDestructiveText,
                        bg = DestructiveBg,
                        contentDescription = stringResource(R.string.dynamic_bar_clear_all),
                        onClick = {
                            event.items.forEach { interactor.removeClipboardItem(it.id) }
                            interactor.dismissEvent(event)
                        },
                    )
                }
                ActionIconButton(
                    icon = Icons.Filled.Close,
                    tint = IslandTone.ACCENT.tint,
                    bg = IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg),
                    contentDescription = stringResource(R.string.dynamic_bar_dismiss),
                    onClick = { interactor.dismissEvent(event) },
                )
            }
        },
        actions = {
            if (event.items.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(SpaceMd)) {
                    event.items.forEach { item -> ClipboardStashItem(item, interactor) }
                }
            } else {
                ClipboardSingleItem(event, interactor)
            }
        },
    )
}

@Composable
private fun ClipboardStashItem(
    item: IslandEvent.ClipboardItem,
    interactor: IslandActions,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeSm)
            .background(DarkCard.copy(alpha = AlphaGlass))
            .clickable {
                if (item.isImage && item.imageUri != null) interactor.copyUriToClipboard(item.imageUri)
                else interactor.copyToClipboard(item.preview)
            }
            .padding(SpaceLg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SpaceLg),
    ) {
        if (item.isImage) {
            Box(
                modifier = Modifier
                    .size(SizeCompactIcon)
                    .clip(ShapeCompact)
                    .background(IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Photo, null, tint = IslandTone.ACCENT.tint, modifier = Modifier.size(18.dp))
            }
        } else if (item.isUrl) {
            Box(
                modifier = Modifier
                    .size(SizeCompactIcon)
                    .clip(ShapeCompact)
                    .background(IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Link, null, tint = IslandTone.ACCENT.tint, modifier = Modifier.size(18.dp))
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
            if (item.isImage) {
                Text(
                    stringResource(R.string.dynamic_bar_image),
                    color = OnCardText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
                if (item.preview.isNotEmpty()) {
                    Text(
                        item.preview,
                        color = SubtleGray,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    item.preview,
                    color = OnCardText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            Icons.Filled.ContentCopy,
            null,
            tint = IslandTone.ACCENT.tint,
            modifier = Modifier
                .size(SizeIconSm)
                .clickable {
                    if (item.isImage && item.imageUri != null) interactor.copyUriToClipboard(item.imageUri)
                    else interactor.copyToClipboard(item.preview)
                },
        )
    }
}

@Composable
private fun ClipboardSingleItem(event: IslandEvent.Clipboard, interactor: IslandActions) {
    if (event.preview.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeSm)
                .background(DarkCard.copy(alpha = AlphaGlass))
                .clickable {
                    interactor.copyToClipboard(event.preview)
                    interactor.collapseIsland()
                }
                .padding(SpaceLg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpaceLg),
        ) {
            if (event.isUrl) {
                Box(
                    modifier = Modifier
                        .size(SizeCompactIcon)
                        .clip(ShapeCompact)
                        .background(IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Link, null, tint = IslandTone.ACCENT.tint, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                event.preview,
                color = OnCardText,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Filled.ContentCopy,
                null,
                tint = IslandTone.ACCENT.tint,
                modifier = Modifier
                    .size(SizeIconSm)
                    .wrapContentWidth()
                    .clickable {
                        interactor.copyToClipboard(event.preview)
                        interactor.collapseIsland()
                    },
            )
        }
    }

    if (event.isUrl) {
        ActionChip(
            label = stringResource(R.string.dynamic_bar_open),
            icon = Icons.Filled.Link,
            color = IslandTone.ACCENT.tint,
            bg = IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                interactor.openUrl(event.preview)
                interactor.collapseIsland()
            },
        )
    }
}

@Composable
internal fun RowScope.CompactClipboardRow(
    event: IslandEvent.Clipboard,
    interactor: IslandActions,
) {
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.ContentCopy, null, tint = IslandTone.ACCENT.tint, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(SpaceLg))
    Text(
        event.preview.ifEmpty { stringResource(if (event.isImage) R.string.dynamic_bar_image_copied else R.string.dynamic_bar_copied) },
        color = OnCardText,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
    Spacer(Modifier.width(SpaceMd))
    Surface(
        onClick = { interactor.dismissEvent(event) },
        shape = ShapeChip,
        color = IslandTone.ACCENT.tint.copy(alpha = AlphaIconBg),
    ) {
        Text(
            stringResource(R.string.dynamic_bar_dismiss),
            color = IslandTone.ACCENT.tint,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = SpaceLg, vertical = SpaceSm),
        )
    }
}
