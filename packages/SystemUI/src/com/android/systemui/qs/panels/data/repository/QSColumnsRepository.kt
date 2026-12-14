/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.qs.panels.data.repository

import android.content.Context
import android.content.res.Resources
import android.database.ContentObserver
import android.ext.settings.ExtSettings
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.common.ui.data.repository.ConfigurationRepository
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.util.kotlin.emitOnStart
import com.android.systemui.util.kotlin.mapDirect
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine

@SysUISingleton
class QSColumnsRepository
@Inject
constructor(
    @ShadeDisplayAware private val resources: Resources,
    @ShadeDisplayAware configurationRepository: ConfigurationRepository,
    @Application private val context: Context,
) {
    /**
     * The number of columns the user chose in Graphium > Extra features, 2 to 6, or 0 for the
     * number the device chooses.
     */
    private val columnsOverride: Flow<Int> = callbackFlow {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(readColumnsOverride())
                }
            }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.QS_COLUMNS),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        trySend(readColumnsOverride())
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun readColumnsOverride(): Int =
        ExtSettings.QS_COLUMNS.get(context).takeIf { it in MIN_COLUMNS..MAX_COLUMNS } ?: 0

    private fun Flow<Int>.withOverride(): Flow<Int> =
        combine(this, columnsOverride) { device, chosen -> if (chosen > 0) chosen else device }

    val splitShadeColumns: Flow<Int> =
        configurationRepository.onConfigurationChange.emitOnStart().mapDirect {
            resources.getInteger(R.integer.quick_settings_split_shade_num_columns)
        }.withOverride()
    val dualShadeColumns: Flow<Int> =
        configurationRepository.onConfigurationChange.emitOnStart().mapDirect {
            resources.getInteger(R.integer.quick_settings_dual_shade_num_columns)
        }.withOverride()
    val columns: Flow<Int> =
        configurationRepository.onConfigurationChange.emitOnStart().mapDirect {
            resources.getInteger(R.integer.quick_settings_infinite_grid_num_columns)
        }.withOverride()
    val defaultColumns: Int =
        resources.getInteger(R.integer.quick_settings_infinite_grid_num_columns)

    private companion object {
        const val MIN_COLUMNS = 2
        const val MAX_COLUMNS = 6
    }
}
