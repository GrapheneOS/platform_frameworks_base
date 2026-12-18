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
import android.content.IntentFilter
import android.content.SharedPreferences
import androidx.core.content.edit
import com.android.systemui.backup.BackupHelper
import com.android.systemui.backup.BackupHelper.Companion.ACTION_RESTORE_FINISHED
import com.android.systemui.broadcast.BroadcastDispatcher
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.desktop.domain.interactor.DesktopInteractor
import com.android.systemui.log.LogBuffer
import com.android.systemui.log.core.Logger
import com.android.systemui.qs.panels.shared.flags.QsLayoutMode
import com.android.systemui.qs.panels.shared.model.PanelsLog
import com.android.systemui.qs.panels.shared.model.MAX_FOLDERS
import com.android.systemui.qs.panels.shared.model.MEDIA_MIN_WIDTH
import com.android.systemui.qs.panels.shared.model.QsFolderModel
import com.android.systemui.qs.panels.shared.model.QsShadeComponent
import com.android.systemui.qs.panels.shared.model.QsShadeComponentOrdering
import com.android.systemui.qs.panels.shared.model.TileShapes
import com.android.systemui.qs.pipeline.shared.InternetTileMigration.logMigration
import com.android.systemui.qs.pipeline.shared.InternetTileMigration.migrateInternetTile
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.pipeline.shared.TilesUpgradePath
import com.android.systemui.settings.UserFileManager
import com.android.systemui.user.data.repository.UserRepository
import com.android.systemui.util.kotlin.SharedPreferencesExt.observe
import com.android.systemui.util.kotlin.emitOnStart
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Repository for QS user preferences. */
@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class QSPreferencesRepository
@Inject
constructor(
    private val userFileManager: UserFileManager,
    private val userRepository: UserRepository,
    private val defaultLargeTilesRepository: DefaultLargeTilesRepository,
    private val defaultTileLayoutRepository: DefaultTileLayoutRepository,
    private val defaultQsShadeComponentsRepository: DefaultQsShadeComponentsRepository,
    private val desktopInteractor: DesktopInteractor,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    @PanelsLog private val logBuffer: LogBuffer,
    broadcastDispatcher: BroadcastDispatcher,
) {
    private val logger by lazy { Logger(logBuffer, TAG) }

    private val backupRestorationEvents: Flow<Unit> =
        broadcastDispatcher
            .broadcastFlow(
                filter = IntentFilter(ACTION_RESTORE_FINISHED),
                flags = Context.RECEIVER_NOT_EXPORTED,
                permission = BackupHelper.PERMISSION_SELF,
            )
            .onEach { logger.i("Restored state for QS preferences.") }
            .emitOnStart()

    /** Master switch determining whether QS Layout Mode customization is enabled. */
    val isLayoutModeEnabled: Flow<Boolean> =
        if (!QsLayoutMode.isEnabled) {
            flowOf(false)
        } else {
            desktopInteractor.useDesktopStatusBar.map { !it }.distinctUntilChanged()
        }

    /** Synchronous check for whether QS Layout Mode customization is enabled. */
    val isLayoutModeEnabledSync: Boolean
        get() = QsLayoutMode.isEnabled && !desktopInteractor.useDesktopStatusBar.value

    /** Set of [TileSpec] to display as large tiles for the current user. */
    val largeTilesSpecs: Flow<Set<TileSpec>> =
        combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
            .flatMapLatest { (_, userInfo) ->
                val prefs = getSharedPrefs(userInfo.id)
                prefs.observe().emitOnStart().map {
                    val loaded = prefs.getLargeTilesSpecs()
                    loaded.migrateInternetTile().also {
                        if (loaded != it) {
                            logger.logMigration()
                            writeLargeTileSpecs(it, changeDefault = false)
                        }
                    }
                }
            }
            .flowOn(backgroundDispatcher)

    /** The Quick Settings folder of the current user. */
    val folder: Flow<QsFolderModel> =
        combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
            .flatMapLatest { (_, userInfo) ->
                val prefs = getSharedPrefs(userInfo.id)
                prefs.observe().emitOnStart().map { prefs.getFolder() }
            }
            .flowOn(backgroundDispatcher)

    /** The second and third folder of the current user. They are off until they are added. */
    val extraFolders: Flow<List<QsFolderModel>> =
        combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
            .flatMapLatest { (_, userInfo) ->
                val prefs = getSharedPrefs(userInfo.id)
                prefs.observe().emitOnStart().map { prefs.getExtraFolders() }
            }
            .flowOn(backgroundDispatcher)

    /** The heights of the tiles of the current user. */
    val tileShapes: Flow<TileShapes> =
        combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
            .flatMapLatest { (_, userInfo) ->
                val prefs = getSharedPrefs(userInfo.id)
                prefs.observe().emitOnStart().map { prefs.getTileShapes() }
            }
            .flowOn(backgroundDispatcher)

    fun getTileShapes(): TileShapes =
        getSharedPrefs(userRepository.getSelectedUserInfo().id).getTileShapes()

    fun writeTileShapes(shapes: TileShapes) {
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            putStringSet(TALL_TILES_KEY, shapes.tall.map { it.spec }.toSet())
            putStringSet(LONG_TILES_KEY, shapes.long.map { it.spec }.toSet())
            putInt(MEDIA_WIDTH_KEY, shapes.mediaWidth)
            putInt(MEDIA_HEIGHT_KEY, shapes.mediaHeight)
        }
    }

    private fun SharedPreferences.getTileShapes(): TileShapes {
        fun read(key: String) = getStringSet(key, null)?.map { TileSpec.create(it) }?.toSet()
        return TileShapes(
            tall = read(TALL_TILES_KEY) ?: defaultShapes.tall,
            long = read(LONG_TILES_KEY) ?: emptySet(),
            mediaWidth = getInt(MEDIA_WIDTH_KEY, MEDIA_MIN_WIDTH),
            mediaHeight = getInt(MEDIA_HEIGHT_KEY, 2),
        )
    }

    /** Whether the slider tiles were already added to the tiles of [userId]. */
    fun areSliderTilesPlaced(userId: Int): Boolean =
        getSharedPrefs(userId).getBoolean(SLIDER_TILES_PLACED_KEY, false)

    /** Records that the slider tiles of [userId] were dealt with. */
    fun setSliderTilesPlaced(userId: Int) {
        getSharedPrefs(userId).edit { putBoolean(SLIDER_TILES_PLACED_KEY, true) }
    }

    /** Gives [sliders], just added to the tiles of [userId], their default shape. */
    fun prepareAddedSliderTiles(userId: Int, sliders: Collection<TileSpec>) {
        with(getSharedPrefs(userId)) {
            val shapes = getTileShapes()
            val folder = getFolder()
            edit {
                putStringSet(
                    TALL_TILES_KEY,
                    (shapes.tall + sliders.filter { it in defaultShapes.tall })
                        .map { it.spec }
                        .toSet(),
                )
                putString(
                    FOLDER_TILES_KEY,
                    folder.remove(sliders).tiles.joinToString(SEPARATOR) { it.spec },
                )
            }
        }
    }

    val defaultShapes: TileShapes
        get() = defaultTileLayoutRepository.defaultShapes

    val defaultFolder: QsFolderModel
        get() = defaultTileLayoutRepository.defaultFolder

    /** Goes back to the default folder and tile heights for the current user. */
    fun resetFolderAndShapes() {
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            remove(FOLDER_ENABLED_KEY)
            remove(FOLDER_TILES_KEY)
            remove(FOLDER_ROW_KEY)
            remove(FOLDER_COLUMN_KEY)
            for (index in 1 until MAX_FOLDERS) {
                remove(folderKey(index, FOLDER_ENABLED_KEY))
                remove(folderKey(index, FOLDER_TILES_KEY))
                remove(folderKey(index, FOLDER_ROW_KEY))
                remove(folderKey(index, FOLDER_COLUMN_KEY))
            }
            remove(TALL_TILES_KEY)
            remove(LONG_TILES_KEY)
            remove(MEDIA_WIDTH_KEY)
            remove(MEDIA_TOUCHED_KEY)
            remove(MEDIA_HEIGHT_KEY)
        }
    }

    /**
     * Whether the user moved, resized or removed the media player tile. Until then it stays at
     * the end of the tiles.
     */
    fun isMediaTileTouched(): Boolean =
        getSharedPrefs(userRepository.getSelectedUserInfo().id)
            .getBoolean(MEDIA_TOUCHED_KEY, false)

    fun setMediaTileTouched() {
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            putBoolean(MEDIA_TOUCHED_KEY, true)
        }
    }

    fun getFolder(): QsFolderModel =
        getSharedPrefs(userRepository.getSelectedUserInfo().id).getFolder()

    fun writeFolder(folder: QsFolderModel) {
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            putBoolean(FOLDER_ENABLED_KEY, folder.enabled)
            putString(FOLDER_TILES_KEY, folder.tiles.joinToString(SEPARATOR) { it.spec })
            putInt(FOLDER_ROW_KEY, folder.row)
            putInt(FOLDER_COLUMN_KEY, folder.column)
        }
    }

    fun getExtraFolders(): List<QsFolderModel> =
        getSharedPrefs(userRepository.getSelectedUserInfo().id).getExtraFolders()

    /** Saves the folder at [index], 1 or 2: the first one is [writeFolder]. */
    fun writeExtraFolder(index: Int, folder: QsFolderModel) {
        require(index in 1 until MAX_FOLDERS)
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            putBoolean(folderKey(index, FOLDER_ENABLED_KEY), folder.enabled)
            putString(
                folderKey(index, FOLDER_TILES_KEY),
                folder.tiles.joinToString(SEPARATOR) { it.spec },
            )
            putInt(folderKey(index, FOLDER_ROW_KEY), folder.row)
            putInt(folderKey(index, FOLDER_COLUMN_KEY), folder.column)
        }
    }

    private fun SharedPreferences.getExtraFolders(): List<QsFolderModel> =
        (1 until MAX_FOLDERS).map { index ->
            val tiles =
                getString(folderKey(index, FOLDER_TILES_KEY), null)
                    ?.split(SEPARATOR)
                    ?.map { TileSpec.create(it) }
                    ?.filter { it != TileSpec.Invalid }
                    ?.distinct()
                    ?.take(QsFolderModel.CAPACITY)
            QsFolderModel(
                enabled = getBoolean(folderKey(index, FOLDER_ENABLED_KEY), false),
                tiles = tiles ?: emptyList(),
                row = getInt(folderKey(index, FOLDER_ROW_KEY), 0),
                column = getInt(folderKey(index, FOLDER_COLUMN_KEY), 0),
            )
        }

    /** The key of a folder setting: the first folder keeps the names it always had. */
    private fun folderKey(index: Int, key: String) = "${key}_$index"

    private fun SharedPreferences.getFolder(): QsFolderModel {
        val tiles =
            getString(FOLDER_TILES_KEY, null)
                ?.split(SEPARATOR)
                ?.map { TileSpec.create(it) }
                ?.filter { it != TileSpec.Invalid }
                ?.distinct()
                ?.take(QsFolderModel.CAPACITY)
        return QsFolderModel(
            enabled = getBoolean(FOLDER_ENABLED_KEY, defaultFolder.enabled),
            tiles = tiles ?: defaultFolder.tiles,
            row = getInt(FOLDER_ROW_KEY, 0),
            column = getInt(FOLDER_COLUMN_KEY, 0),
        )
    }

    /** Order of [QsShadeComponent] to display in the QS single shade for the current user. */
    val qsSingleShadeComponents: Flow<QsShadeComponentOrdering> =
        qsShadeComponents(
            SINGLE_SHADE_COMPONENTS_KEY,
            defaultQsShadeComponentsRepository.defaultSingleShadeComponents,
        )

    /** Order of [QsShadeComponent] to display in the QS dual shade for the current user. */
    val qsDualShadeComponents: Flow<QsShadeComponentOrdering> =
        qsShadeComponents(
            DUAL_SHADE_COMPONENTS_KEY,
            defaultQsShadeComponentsRepository.defaultDualShadeComponents,
        )

    private fun qsShadeComponents(
        key: String,
        defaultOrdering: QsShadeComponentOrdering,
    ): Flow<QsShadeComponentOrdering> {
        return isLayoutModeEnabled.flatMapLatest { enabled ->
            if (enabled) {
                combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
                    .flatMapLatest { (_, userInfo) ->
                        val prefs = getSharedPrefs(userInfo.id)
                        prefs.observe().emitOnStart().map {
                            prefs.getShadeComponents(key, defaultOrdering)
                        }
                    }
                    .flowOn(backgroundDispatcher)
            } else {
                emptyFlow()
            }
        }
    }

    /** Whether or not the edit icon tooltip was shown for the current user. */
    val editTooltipShown: Flow<Boolean> =
        combine(backupRestorationEvents, userRepository.selectedUserInfo, ::Pair)
            .flatMapLatest { (_, userInfo) ->
                val prefs = getSharedPrefs(userInfo.id)
                prefs.observe().emitOnStart().map {
                    prefs.getBoolean(EDIT_TOOLTIP_SHOWN_KEY, false)
                }
            }
            .flowOn(backgroundDispatcher)

    /** Sets for the current user the set of [TileSpec] to display as large tiles. */
    fun writeLargeTileSpecs(specs: Set<TileSpec>, changeDefault: Boolean = true) {
        with(getSharedPrefs(userRepository.getSelectedUserInfo().id)) {
            writeLargeTileSpecs(specs)
            if (changeDefault) {
                setLargeTilesDefault(false)
            }
        }
    }

    /** Remove the set of [TileSpec] from the current large tiles. */
    fun removeLargeTileSpecs(specs: Set<TileSpec>) {
        with(getSharedPrefs(userRepository.getSelectedUserInfo().id)) {
            val largeSpecs = getLargeTilesSpecs()
            writeLargeTileSpecs(largeSpecs - specs)
            setLargeTilesDefault(false)
        }
    }

    /**
     * Write for the current user the list of [QsShadeComponent] to display for the QS single shade.
     */
    fun writeQsSingleShadeComponents(ordering: QsShadeComponentOrdering) {
        writeQsShadeComponents(dualShade = false, ordering)
    }

    /**
     * Write for the current user the list of [QsShadeComponent] to display for the QS dual shade.
     */
    fun writeQsDualShadeComponents(ordering: QsShadeComponentOrdering) {
        writeQsShadeComponents(dualShade = true, ordering)
    }

    private fun writeQsShadeComponents(dualShade: Boolean, ordering: QsShadeComponentOrdering) {
        if (!isLayoutModeEnabledSync) return

        getSharedPrefs(userRepository.getSelectedUserInfo().id).apply {
            if (dualShade) {
                writeDualShadeComponents(ordering)
            } else {
                writeSingleShadeComponents(ordering)
            }
        }
    }

    /** Sets the value for whether or not the edit icon tooltip was shown for the current user. */
    fun writeEditTooltipShown(value: Boolean) {
        getSharedPrefs(userRepository.getSelectedUserInfo().id).edit {
            putBoolean(EDIT_TOOLTIP_SHOWN_KEY, value)
        }
    }

    fun getLargeTilesForUser(userId: Int): Set<TileSpec> {
        return getSharedPrefs(userId).getLargeTilesSpecs()
    }

    fun setLargeTilesForUser(userId: Int, largeTiles: Set<TileSpec>) {
        getSharedPrefs(userId).writeLargeTileSpecs(largeTiles)
    }

    suspend fun deleteLargeTileDataJob() {
        userRepository.selectedUserInfo.collect { userInfo ->
            getSharedPrefs(userInfo.id)
                .edit()
                .remove(LARGE_TILES_SPECS_KEY)
                .remove(LARGE_TILES_DEFAULT_KEY)
                .apply()
        }
    }

    private fun SharedPreferences.writeLargeTileSpecs(specs: Set<TileSpec>) {
        edit().putStringSet(LARGE_TILES_SPECS_KEY, specs.map { it.spec }.toSet()).apply()
    }

    private fun SharedPreferences.getLargeTilesSpecs(): Set<TileSpec> {
        return getStringSet(
                LARGE_TILES_SPECS_KEY,
                defaultLargeTilesRepository.defaultLargeTiles.map { it.spec }.toSet(),
            )
            ?.map { TileSpec.create(it) }
            ?.toSet() ?: defaultLargeTilesRepository.defaultLargeTiles
    }

    private fun SharedPreferences.writeSingleShadeComponents(ordering: QsShadeComponentOrdering) {
        edit {
            putString(
                SINGLE_SHADE_COMPONENTS_KEY,
                ordering.elements.joinToString(SEPARATOR) { it.name },
            )
        }
    }

    private fun SharedPreferences.writeDualShadeComponents(ordering: QsShadeComponentOrdering) {
        edit {
            putString(
                DUAL_SHADE_COMPONENTS_KEY,
                ordering.elements.joinToString(SEPARATOR) { it.name },
            )
        }
    }

    private fun SharedPreferences.getShadeComponents(
        key: String,
        defaultOrdering: QsShadeComponentOrdering,
    ): QsShadeComponentOrdering {
        val storedString = getString(key, null)
        val components = storedString?.split(SEPARATOR)?.map { QsShadeComponent.valueOf(it) }
        return if (components != null) {
            try {
                QsShadeComponentOrdering(components)
            } catch (e: IllegalArgumentException) {
                defaultOrdering
            }
        } else {
            defaultOrdering
        }
    }

    /**
     * Sets the initial set of large tiles. One of the following cases will happen:
     * * If we are setting the default set (no value stored in settings for the list of tiles), set
     *   the large tiles based on [defaultLargeTilesRepository]. We do this to signal future reboots
     *   that we have performed the upgrade path once. In this case, we will mark that we set them
     *   as the default in case a restore needs to modify them later.
     * * If we got a list of tiles restored from a device and nothing has modified the list of
     *   tiles, set all the restored tiles to large. Note that if we also restored a set of large
     *   tiles before this was called, [LARGE_TILES_DEFAULT_KEY] will be false and we won't
     *   overwrite it.
     * * If we got a list of tiles from settings, we consider that we upgraded in place and then we
     *   will set all those tiles to large IF there's no current set of large tiles.
     *
     * Even if largeTilesSpec is read Eagerly before we know if we are in an initial state, because
     * we are not writing the default values to the SharedPreferences, the file will not contain the
     * key and this call will succeed, as long as there hasn't been any calls to setLargeTilesSpecs
     * for that user before.
     */
    fun setInitialOrUpgradeLargeTiles(upgradePath: TilesUpgradePath, userId: Int) {
        with(getSharedPrefs(userId)) {
            when (upgradePath) {
                is TilesUpgradePath.DefaultSet -> {
                    writeLargeTileSpecs(defaultLargeTilesRepository.defaultLargeTiles)
                    logger.i("Large tiles set to default on init")
                    setLargeTilesDefault(true)
                }
                is TilesUpgradePath.RestoreFromBackup -> {
                    if (
                        getBoolean(LARGE_TILES_DEFAULT_KEY, false) ||
                            !contains(LARGE_TILES_SPECS_KEY)
                    ) {
                        writeLargeTileSpecs(upgradePath.value)
                        logger.i("Tiles restored from backup set to large: ${upgradePath.value}")
                        setLargeTilesDefault(false)
                    }
                }
                is TilesUpgradePath.ReadFromSettings -> {
                    if (!contains(LARGE_TILES_SPECS_KEY)) {
                        writeLargeTileSpecs(upgradePath.value)
                        logger.i("Tiles read from settings set to large: ${upgradePath.value}")
                        setLargeTilesDefault(false)
                    }
                }
            }
        }
    }

    private fun SharedPreferences.setLargeTilesDefault(value: Boolean) {
        edit().putBoolean(LARGE_TILES_DEFAULT_KEY, value).apply()
    }

    private fun getSharedPrefs(userId: Int): SharedPreferences {
        return userFileManager.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE, userId)
    }

    companion object {
        private const val TAG = "QSPreferencesRepository"
        private const val LARGE_TILES_SPECS_KEY = "large_tiles_specs"
        private const val LARGE_TILES_DEFAULT_KEY = "large_tiles_default"
        private const val SINGLE_SHADE_COMPONENTS_KEY = "single_shade_components"
        private const val DUAL_SHADE_COMPONENTS_KEY = "dual_shade_components"
        private const val EDIT_TOOLTIP_SHOWN_KEY = "edit_tooltip_shown"
        private const val FOLDER_ENABLED_KEY = "folder_enabled"
        private const val FOLDER_TILES_KEY = "folder_tiles_specs"
        private const val FOLDER_ROW_KEY = "folder_row"
        private const val FOLDER_COLUMN_KEY = "folder_column"
        private const val TALL_TILES_KEY = "tall_tiles_specs"
        private const val LONG_TILES_KEY = "long_tiles_specs"
        private const val MEDIA_WIDTH_KEY = "media_player_width"
        private const val MEDIA_TOUCHED_KEY = "media_player_touched"
        private const val MEDIA_HEIGHT_KEY = "media_player_height"
        private const val SLIDER_TILES_PLACED_KEY = "slider_tiles_placed"
        private const val SEPARATOR = ","
        const val FILE_NAME = "quick_settings_prefs"
    }
}
