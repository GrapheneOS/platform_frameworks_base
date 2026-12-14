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

package com.android.systemui.dynamicisland.domain.interactor

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.DynamicIslandSettingsRepository
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.statusbar.chips.call.ui.viewmodel.CallChipViewModel
import com.android.systemui.statusbar.chips.screenrecord.ui.viewmodel.ScreenRecordChipViewModel
import com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel
import com.android.systemui.statusbar.chips.ui.model.OngoingActivityChipModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * While the Dynamic Island is on, the status bar does not also show the chips for what the island
 * shows (calls, screen recording, timers and ongoing notifications). Chips for other things, such
 * as casting, stay.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class DynamicIslandChipFilter @Inject constructor(private val settings: DynamicIslandSettingsRepository) {

    /** The sources whose chips the island has taken over; empty while the island is off. */
    private val replaced: Flow<Set<IslandSourceType>> =
        settings.isEnabled
            .flatMapLatest { enabled ->
                if (!enabled) {
                    flowOf(emptySet())
                } else {
                    val types =
                        listOf(
                            IslandSourceType.CALLS,
                            IslandSourceType.PRIVACY_RECORDING,
                            IslandSourceType.TIMER_ALARM,
                            IslandSourceType.NOTIFICATIONS,
                        )
                    combine(types.map { settings.isSourceEnabled(it) }) { on ->
                        types.zip(on).filter { it.second }.map { it.first }.toSet()
                    }
                }
            }
            .distinctUntilChanged()

    /** [chips] without the ones the island shows. */
    fun filter(chips: Flow<MultipleOngoingActivityChipsModel>): Flow<MultipleOngoingActivityChipsModel> =
        combine(chips, replaced) { model, replacedSources ->
            if (replacedSources.isEmpty()) {
                model
            } else {
                model.copy(
                    active = model.active.filterNot { it.isShownByIsland(replacedSources) },
                    overflow = model.overflow.filterNot { it.isShownByIsland(replacedSources) },
                )
            }
        }

    private fun OngoingActivityChipModel.Active.isShownByIsland(
        sources: Set<IslandSourceType>
    ): Boolean =
        when {
            key == ScreenRecordChipViewModel.KEY -> IslandSourceType.PRIVACY_RECORDING in sources
            key.startsWith(CallChipViewModel.KEY_PREFIX) -> IslandSourceType.CALLS in sources
            // Any other chip that comes from a notification (timers, promoted ongoing)
            notificationKey != null ->
                IslandSourceType.TIMER_ALARM in sources || IslandSourceType.NOTIFICATIONS in sources
            else -> false
        }
}
