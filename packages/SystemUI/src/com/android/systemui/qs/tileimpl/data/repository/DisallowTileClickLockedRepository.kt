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

package com.android.systemui.qs.tileimpl.data.repository

import android.provider.Settings
import androidx.annotation.WorkerThread
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.qs.flags.QSGlobalLock
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.tiles.AirplaneModeTile
import com.android.systemui.qs.tiles.BatterySaverTile
import com.android.systemui.qs.tiles.BluetoothTile
import com.android.systemui.qs.tiles.ColorCorrectionTile
import com.android.systemui.qs.tiles.ColorInversionTile
import com.android.systemui.qs.tiles.DeviceControlsTile
import com.android.systemui.qs.tiles.FlashlightTile
import com.android.systemui.qs.tiles.InternetTileNewImpl
import com.android.systemui.qs.tiles.MobileDataTile
import com.android.systemui.qs.tiles.NightDisplayTile
import com.android.systemui.qs.tiles.QRCodeScannerTile
import com.android.systemui.qs.tiles.ReduceBrightColorsTile
import com.android.systemui.qs.tiles.RotationLockTile
import com.android.systemui.qs.tiles.UiModeNightTile
import com.android.systemui.qs.tiles.WifiTile
import com.android.systemui.util.settings.SecureSettings
import javax.inject.Inject

@SysUISingleton
class DisallowTileClickLockedRepository
@Inject
constructor(private val secureSettings: SecureSettings) {
    /** Checks the user's setting and the tile allowlist. The caller checks the device lock state. */
    @WorkerThread
    fun isTileClickDisallowedWhenDeviceIsLocked(forUser: Int, tileSpec: TileSpec): Boolean {
        return !QSGlobalLock.isUnexpectedlyInLegacyMode() &&
            tileSpec !is TileSpec.CustomTileSpec &&
            tileSpec !in allowedList &&
            secureSettings.getBoolForUser(Settings.Secure.QS_TILES_DISALLOW_LOCKED, false, forUser)
    }

    private companion object {
        val allowedList =
            setOf(
                TileSpec.create(BatterySaverTile.TILE_SPEC),
                TileSpec.create(ColorCorrectionTile.TILE_SPEC),
                TileSpec.create(ColorInversionTile.TILE_SPEC),
                TileSpec.create(DeviceControlsTile.TILE_SPEC),
                TileSpec.create(FlashlightTile.TILE_SPEC),
                TileSpec.create(NightDisplayTile.TILE_SPEC),
                TileSpec.create(QRCodeScannerTile.TILE_SPEC),
                TileSpec.create(ReduceBrightColorsTile.TILE_SPEC),
                TileSpec.create(RotationLockTile.TILE_SPEC),
                TileSpec.create(UiModeNightTile.TILE_SPEC),
            )

        val blockedListUnused =
            setOf(
                TileSpec.create(BluetoothTile.TILE_SPEC),
                TileSpec.create(WifiTile.TILE_SPEC),
                TileSpec.create(InternetTileNewImpl.TILE_SPEC),
                TileSpec.create(MobileDataTile.TILE_SPEC),
                TileSpec.create(AirplaneModeTile.TILE_SPEC),
            )
    }
}
