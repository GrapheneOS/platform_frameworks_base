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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.systemui.dynamicbar.domain.DynamicBarInteractor
import com.android.systemui.dynamicbar.events.model.IslandEvent
import com.android.systemui.dynamicbar.shared.*
import com.android.systemui.res.R

/** Every notification the bar holds, newest first. A tap opens one; the cross removes it. */
@Composable
internal fun KeyguardNotificationList(interactor: IslandActions, onCollapse: () -> Unit) {
    val state = (interactor as? DynamicBarInteractor)?.uiState?.collectAsStateWithLifecycle()
    val notifications =
        state?.value?.events
            ?.filterIsInstance<IslandEvent.Notification>()
            ?.sortedByDescending { it.createdAt }
            .orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(notifications, key = { it.id }) { notification ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.fillMaxWidth()
                        .clickable {
                            interactor.launchNotificationDismissingKeyguard(notification)
                            onCollapse()
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                notification.appIcon?.let {
                    Image(it.toScaledBitmap(32.dp), null, Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        notification.title ?: notification.appName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    notification.text?.let {
                        Text(
                            it,
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = { interactor.dismissEvent(notification) }) {
                    Icon(
                        Icons.Filled.Close,
                        stringResource(R.string.dynamic_bar_dismiss),
                        tint = Color.White.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}
