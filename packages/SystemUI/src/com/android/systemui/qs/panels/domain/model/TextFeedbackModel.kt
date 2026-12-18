/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.qs.panels.domain.model

import com.android.systemui.common.shared.model.Icon

sealed interface TextFeedbackModel {

    data object NoFeedback : TextFeedbackModel

    data class TextFeedback(
        val nameResId: Int,
        val iconResId: Int,
        /** Shown instead of the name of the tile, when it has to say more than that. */
        val text: String? = null,
    ) : TextFeedbackModel

    data class LoadedTextFeedback(val label: String, val icon: Icon.Loaded) : TextFeedbackModel
}
