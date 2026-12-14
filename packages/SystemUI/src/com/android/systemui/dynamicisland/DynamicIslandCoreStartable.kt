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

package com.android.systemui.dynamicisland

import android.util.Log
import com.android.app.tracing.coroutines.launchTraced
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dynamicisland.data.repository.DynamicIslandSettingsRepository
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.data.source.CallIslandSource
import com.android.systemui.dynamicisland.data.source.NotificationIslandSource
import com.android.systemui.dynamicisland.domain.interactor.DynamicIslandInteractor
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProvider
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionFilter
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionType
import com.android.systemui.dynamicisland.shell.DynamicIslandShellCommand
import com.android.systemui.dynamicisland.ui.DynamicIslandWindowController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Entry point of the GraphiumOS Dynamic Island. Starts the window controller, which only shows
 * something while the master switch is on (it is on by default) and a source has content.
 */
@SysUISingleton
class DynamicIslandCoreStartable
@Inject
constructor(
    private val settings: DynamicIslandSettingsRepository,
    private val windowController: DynamicIslandWindowController,
    private val shellCommand: DynamicIslandShellCommand,
    @Background private val bgScope: CoroutineScope,
    private val interactor: DynamicIslandInteractor,
    private val callSource: CallIslandSource,
    private val notificationSource: NotificationIslandSource,
    private val interruptionDecisionProvider: VisualInterruptionDecisionProvider,
) : CoreStartable {

    override fun start() {
        shellCommand.register()
        windowController.start()
        // What the island shows does not also pop up as a heads-up notification
        interruptionDecisionProvider.addFilter(
            object :
                VisualInterruptionFilter(
                    types = setOf(VisualInterruptionType.PEEK),
                    reason = "shown in the Dynamic Island",
                ) {
                override fun shouldSuppress(entry: NotificationEntry): Boolean {
                    val sbn = entry.sbn
                    val type =
                        if (callSource.isIslandCall(sbn)) IslandSourceType.CALLS
                        else notificationSource.islandTypeOf(sbn) ?: return false
                    return interactor.showsInsteadOfHeadsUp(type)
                }
            }
        )
        bgScope.launchTraced("DynamicIslandCoreStartable#start") {
            settings.isEnabled.distinctUntilChanged().collect { enabled ->
                Log.d(TAG, "Dynamic Island enabled=$enabled")
            }
        }
    }

    private companion object {
        const val TAG = "DynamicIsland"
    }
}
