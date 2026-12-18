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

package com.android.systemui.qs.pipeline.domain.autoaddable

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.qs.panels.shared.model.MediaPlayerTile
import com.android.systemui.qs.pipeline.domain.model.AutoAddSignal
import com.android.systemui.qs.pipeline.domain.model.AutoAddTracking
import com.android.systemui.qs.pipeline.domain.model.AutoAddable
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Puts the media player tile first, once: it takes the 2 x 2 cells beside the first folder. It is added once, also for a list of tiles that was
 * saved before the tile existed. If it is removed afterwards, it stays removed.
 */
@SysUISingleton
class MediaPlayerAutoAddable @Inject constructor() : AutoAddable {
    override fun autoAddSignal(userId: Int): Flow<AutoAddSignal> =
        flowOf(AutoAddSignal.Add(MediaPlayerTile.TILE, 0))

    override val autoAddTracking: AutoAddTracking
        get() = AutoAddTracking.IfNotAdded(MediaPlayerTile.TILE)

    override val description = "MediaPlayerAutoAddable ($autoAddTracking)"
}
