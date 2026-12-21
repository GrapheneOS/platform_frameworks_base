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

package com.android.systemui.qs.tiles

import com.android.systemui.qs.QsEventLogger
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.model.TileCategory
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.qs.tiles.base.shared.model.QSTileConfig
import com.android.systemui.qs.tiles.base.shared.model.QSTileUIConfig
import com.android.systemui.res.R
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoMap
import dagger.multibindings.StringKey

/** GraphiumOS Quick Settings tiles: USB / Bluetooth tethering and data SIM, charge to 100% once. */
@Module
interface GraphiumTilesModule {

    @Binds
    @IntoMap
    @StringKey(UsbTetherTile.TILE_SPEC)
    fun bindUsbTetherTile(tile: UsbTetherTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(BluetoothTetherTile.TILE_SPEC)
    fun bindBluetoothTetherTile(tile: BluetoothTetherTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(DataSimTile.TILE_SPEC)
    fun bindDataSimTile(tile: DataSimTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(ChargeFullTile.TILE_SPEC)
    fun bindChargeFullTile(tile: ChargeFullTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(SensorsOffTile.TILE_SPEC)
    fun bindSensorsOffTile(tile: SensorsOffTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(LockdownTile.TILE_SPEC)
    fun bindLockdownTile(tile: LockdownTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(WakeLocksTile.TILE_SPEC)
    fun bindWakeLocksTile(tile: WakeLocksTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(AutoBrightnessTile.TILE_SPEC)
    fun bindAutoBrightnessTile(tile: AutoBrightnessTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(SystemClonerTile.TILE_SPEC)
    fun bindSystemClonerTile(tile: SystemClonerTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(BrightnessSliderTile.TILE_SPEC)
    fun bindBrightnessSliderTile(tile: BrightnessSliderTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(UsbPortTile.TILE_SPEC)
    fun bindUsbPortTile(tile: UsbPortTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(MediaPlayerQsTile.TILE_SPEC)
    fun bindMediaPlayerTile(tile: MediaPlayerQsTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(VolumeSliderTile.TILE_SPEC)
    fun bindVolumeSliderTile(tile: VolumeSliderTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(FrostedTile.TILE_SPEC)
    fun bindFrostedTile(tile: FrostedTile): QSTileImpl<*>

    @Binds
    @IntoMap
    @StringKey(ClearTile.TILE_SPEC)
    fun bindClearTile(tile: ClearTile): QSTileImpl<*>

    companion object {
        private fun config(
            spec: String,
            iconRes: Int,
            labelRes: Int,
            category: TileCategory,
            uiEventLogger: QsEventLogger,
        ) =
            QSTileConfig(
                tileSpec = TileSpec.create(spec),
                uiConfig = QSTileUIConfig.Resource(iconRes = iconRes, labelRes = labelRes),
                instanceId = uiEventLogger.getNewInstanceId(),
                category = category,
            )

        @Provides
        @IntoMap
        @StringKey(UsbTetherTile.TILE_SPEC)
        fun provideUsbTetherTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                UsbTetherTile.TILE_SPEC,
                R.drawable.ic_qs_usb,
                R.string.quick_settings_usb_tether_label,
                TileCategory.CONNECTIVITY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(BluetoothTetherTile.TILE_SPEC)
        fun provideBluetoothTetherTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                BluetoothTetherTile.TILE_SPEC,
                R.drawable.vd_bluetooth,
                R.string.quick_settings_bluetooth_tether_label,
                TileCategory.CONNECTIVITY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(DataSimTile.TILE_SPEC)
        fun provideDataSimTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                DataSimTile.TILE_SPEC,
                R.drawable.ic_shade_sim_card,
                R.string.quick_settings_data_sim_label,
                TileCategory.CONNECTIVITY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(ChargeFullTile.TILE_SPEC)
        fun provideChargeFullTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                ChargeFullTile.TILE_SPEC,
                R.drawable.ic_qs_charge_full,
                R.string.quick_settings_charge_full_label,
                TileCategory.UTILITIES,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(SensorsOffTile.TILE_SPEC)
        fun provideSensorsOffTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                SensorsOffTile.TILE_SPEC,
                R.drawable.ic_qs_sensors_off,
                R.string.quick_settings_sensors_off_label,
                TileCategory.PRIVACY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(LockdownTile.TILE_SPEC)
        fun provideLockdownTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                LockdownTile.TILE_SPEC,
                R.drawable.ic_qs_lockdown,
                R.string.quick_settings_lockdown_label,
                TileCategory.PRIVACY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(WakeLocksTile.TILE_SPEC)
        fun provideWakeLocksTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                WakeLocksTile.TILE_SPEC,
                R.drawable.ic_qs_wake_locks,
                R.string.quick_settings_wake_locks_label,
                TileCategory.UTILITIES,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(AutoBrightnessTile.TILE_SPEC)
        fun provideAutoBrightnessTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                AutoBrightnessTile.TILE_SPEC,
                R.drawable.ic_brightness_full,
                R.string.quick_settings_auto_brightness_label,
                TileCategory.DISPLAY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(SystemClonerTile.TILE_SPEC)
        fun provideSystemClonerTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                SystemClonerTile.TILE_SPEC,
                R.drawable.ic_device_switch_off,
                R.string.quick_settings_system_cloner_label,
                TileCategory.PRIVACY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(BrightnessSliderTile.TILE_SPEC)
        fun provideBrightnessSliderTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                BrightnessSliderTile.TILE_SPEC,
                R.drawable.ic_brightness_full,
                R.string.quick_settings_brightness_slider_label,
                TileCategory.DISPLAY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(MediaPlayerQsTile.TILE_SPEC)
        fun provideMediaPlayerTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                MediaPlayerQsTile.TILE_SPEC,
                R.drawable.ic_island_play,
                R.string.qs_media_player_label,
                TileCategory.DISPLAY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(UsbPortTile.TILE_SPEC)
        fun provideUsbPortTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                UsbPortTile.TILE_SPEC,
                R.drawable.ic_qs_usb,
                R.string.qs_usb_port_label,
                TileCategory.PRIVACY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(VolumeSliderTile.TILE_SPEC)
        fun provideVolumeSliderTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                VolumeSliderTile.TILE_SPEC,
                R.drawable.ic_volume_media,
                R.string.quick_settings_volume_slider_label,
                TileCategory.UTILITIES,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(FrostedTile.TILE_SPEC)
        fun provideFrostedTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                FrostedTile.TILE_SPEC,
                R.drawable.ic_qs_glass_frosted,
                R.string.quick_settings_glass_frosted_label,
                TileCategory.DISPLAY,
                uiEventLogger,
            )

        @Provides
        @IntoMap
        @StringKey(ClearTile.TILE_SPEC)
        fun provideClearTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            config(
                ClearTile.TILE_SPEC,
                R.drawable.ic_qs_glass_clear,
                R.string.quick_settings_glass_clear_label,
                TileCategory.DISPLAY,
                uiEventLogger,
            )
    }
}
