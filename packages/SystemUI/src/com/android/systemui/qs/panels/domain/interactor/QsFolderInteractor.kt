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
import com.android.systemui.qs.panels.shared.model.MAX_FOLDERS
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

    /** All folders, [MAX_FOLDERS] of them, in order. The ones that are not added are off. */
    val folders: StateFlow<List<QsFolderModel>> =
        combine(preferencesInteractor.folder, preferencesInteractor.extraFolders) { first, extra ->
                listOf(first) + extra
            }
            .stateIn(
                scope,
                SharingStarted.Eagerly,
                listOf(preferencesInteractor.defaultFolder) +
                    List(MAX_FOLDERS - 1) { QsFolderModel() },
            )

    /** The stored folders. Use this to make changes, as [folders] updates asynchronously. */
    fun currentFolders(): List<QsFolderModel> =
        listOf(preferencesInteractor.getFolder()) + preferencesInteractor.getExtraFolders()

    /** Saves the folder at [index], 0 to [MAX_FOLDERS] - 1. */
    fun setFolderAt(index: Int, folder: QsFolderModel) {
        if (index == 0) {
            preferencesInteractor.setFolder(folder)
        } else {
            preferencesInteractor.setExtraFolder(index, folder)
        }
    }

    /** Saves all folders. */
    fun setFolders(folders: List<QsFolderModel>) {
        folders.take(MAX_FOLDERS).forEachIndexed { index, folder -> setFolderAt(index, folder) }
    }
}
