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

package com.android.systemui.qs.panels.ui.compose

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * Set by a panel that pins its own footer row. The paginated grid then hands it the build number,
 * page indicator and edit button, to show them in that row instead of under the tiles.
 */
@Stable
class QsFooterHost {
    var gridFooter by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)
}

val LocalQsFooterHost = staticCompositionLocalOf<QsFooterHost?> { null }

/** The height the tile grid can fill, if the panel knows it. The grid fits its rows to it. */
val LocalQsGridHeight = compositionLocalOf<Dp?> { null }
