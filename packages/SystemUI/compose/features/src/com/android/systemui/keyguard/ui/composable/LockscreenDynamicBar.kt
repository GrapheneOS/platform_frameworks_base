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

package com.android.systemui.keyguard.ui.composable

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.android.systemui.dynamicbar.ui.DynamicBarChipViewModel
import com.android.systemui.dynamicbar.ui.compose.DynamicBarKeyguardChip

/** The pill sits above the lock icon and shortcuts; a tap outside the open card closes it. */
@Composable
fun LockscreenDynamicBar(viewModel: DynamicBarChipViewModel, expanded: Boolean) {
    Box(Modifier.fillMaxSize()) {
        if (expanded) {
            Box(
                Modifier.fillMaxSize().pointerInput(viewModel) {
                    detectTapGestures { viewModel.keyguardExpansion.collapse() }
                }
            )
        }
        // The chip takes only the size of what it shows: its blurred background follows it.
        Box(
            modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 140.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            DynamicBarKeyguardChip(viewModel = viewModel)
        }
    }
}
