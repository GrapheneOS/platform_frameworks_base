/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.dynamicisland.data.source

import android.content.Context
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dynamicisland.data.repository.DynamicIslandSettingsRepository
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandContent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The preview in Settings > Graphium > Dynamic Island: a sample activity, then a second one a
 * moment later so the drop on the right shows too. Settings asks for it by changing
 * [android.provider.Settings.Secure.DYNAMIC_ISLAND_PREVIEW].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class PreviewIslandSource
@Inject
constructor(
    private val context: Context,
    settings: DynamicIslandSettingsRepository,
    @Application scope: CoroutineScope,
) : IslandSource {

    private val state = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = state

    init {
        // The first value is what is stored, not a request
        scope.launch { settings.previewTrigger.drop(1).collectLatest { show() } }
    }

    private suspend fun show() {
        val first =
            IslandContent(
                key = "preview-1",
                source = IslandSourceType.NOTIFICATIONS,
                priority = 1000,
                title = "Dynamic Island",
                subtitle = "Preview",
                icon = context.getDrawable(android.R.drawable.ic_dialog_info),
                progress = 0.4f,
                ignoreSourceSwitch = true,
                actions =
                    listOf(
                        IslandAction(
                            "Dismiss",
                            context.getDrawable(android.R.drawable.ic_menu_close_clear_cancel),
                        ) {}
                    ),
            )
        state.value = listOf(first)
        delay(2500)
        // Something new: it comes out of the island on the right
        state.value =
            listOf(
                first,
                IslandContent(
                    key = "preview-2",
                    source = IslandSourceType.NOTIFICATIONS,
                    priority = 900,
                    title = "New notification",
                    icon = context.getDrawable(android.R.drawable.ic_dialog_email),
                    ignoreSourceSwitch = true,
                ),
            )
        delay(6000)
        state.value = emptyList()
    }
}
