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

package com.android.systemui.qs.panels.domain.interactor

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** Reads and changes the Quick Settings folder of the current user. */
@SysUISingleton
class QsFolderInteractor
@Inject
constructor(
    private val preferencesInteractor: QSPreferencesInteractor,
    @Background scope: CoroutineScope,
) {
    val folder: StateFlow<QsFolderModel> =
        preferencesInteractor.folder.stateIn(
            scope,
            SharingStarted.Eagerly,
            preferencesInteractor.defaultFolder,
        )

    /** The stored folder. Use this to make changes, as [folder] updates asynchronously. */
    fun currentFolder(): QsFolderModel = preferencesInteractor.getFolder()

    fun setFolder(folder: QsFolderModel) {
        preferencesInteractor.setFolder(folder)
    }
}
