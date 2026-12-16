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

package com.android.systemui.qs.panels.data.repository

import android.annotation.SuppressLint
import android.content.res.Resources
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.qs.flags.QsSplitInternetTile
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.TileShapes
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.res.R
import javax.inject.Inject

/**
 * The tall tiles and the folder a user starts with, from resources. The order of the tiles and
 * which of them are wide are set next to them.
 */
@SysUISingleton
@SuppressLint("ShadeDisplayAwareContextChecker")
class DefaultTileLayoutRepository @Inject constructor(@Main resources: Resources) {
    val defaultShapes =
        TileShapes(tall = resources.specs(R.array.quick_settings_tall_tiles_default).toSet())

    val defaultFolder =
        QsFolderModel(
            enabled = resources.getBoolean(R.bool.quick_settings_folder_enabled_default),
            tiles =
                resources
                    .specs(
                        if (QsSplitInternetTile.isEnabled) {
                            R.array.quick_settings_folder_tiles_default_split
                        } else {
                            R.array.quick_settings_folder_tiles_default
                        }
                    )
                    .distinct()
                    .take(QsFolderModel.CAPACITY),
        )

    private fun Resources.specs(id: Int): List<TileSpec> =
        getStringArray(id).map { TileSpec.create(it) }.filter { it != TileSpec.Invalid }
}
