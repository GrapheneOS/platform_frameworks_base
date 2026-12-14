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

package com.android.systemui.dynamicisland.dagger

import com.android.systemui.CoreStartable
import com.android.systemui.dynamicisland.DynamicIslandCoreStartable
import com.android.systemui.dynamicisland.data.source.AutomationIslandSource
import com.android.systemui.dynamicisland.data.source.CallIslandSource
import com.android.systemui.dynamicisland.data.source.ConnectivityIslandSource
import com.android.systemui.dynamicisland.data.source.DeviceStateIslandSource
import com.android.systemui.dynamicisland.data.source.UpcomingIslandSource
import com.android.systemui.dynamicisland.data.source.ChargingIslandSource
import com.android.systemui.dynamicisland.data.source.DemoIslandSource
import com.android.systemui.dynamicisland.data.source.MediaIslandSource
import com.android.systemui.dynamicisland.data.source.NotificationIslandSource
import com.android.systemui.dynamicisland.data.source.PreviewIslandSource
import com.android.systemui.dynamicisland.data.source.PrivacyIslandSource
import com.android.systemui.dynamicisland.domain.IslandSource
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds

/** Dagger module of the GraphiumOS Dynamic Island. */
@Module
interface DynamicIslandModule {
    /** Starts the Dynamic Island. */
    @Binds
    @IntoMap
    @ClassKey(DynamicIslandCoreStartable::class)
    fun bindDynamicIslandCoreStartable(impl: DynamicIslandCoreStartable): CoreStartable

    /** All sources of the island; real sources are added with @IntoSet. */
    @Multibinds fun islandSources(): Set<IslandSource>

    /** An ongoing phone call. */
    @Binds @IntoSet fun bindCallIslandSource(impl: CallIslandSource): IslandSource

    /** Media that is playing. */
    @Binds @IntoSet fun bindMediaIslandSource(impl: MediaIslandSource): IslandSource

    /** Timers, alarms and promoted ongoing notifications. */
    @Binds @IntoSet fun bindNotificationIslandSource(impl: NotificationIslandSource): IslandSource

    /** A charger being plugged in. */
    @Binds @IntoSet fun bindChargingIslandSource(impl: ChargingIslandSource): IslandSource

    /** Microphone, camera, location and screen recording. */
    @Binds @IntoSet fun bindPrivacyIslandSource(impl: PrivacyIslandSource): IslandSource

    /** Hotspot, VPN and Bluetooth devices. */
    @Binds @IntoSet fun bindConnectivityIslandSource(impl: ConnectivityIslandSource): IslandSource

    /** Low battery, flashlight and Do Not Disturb. */
    @Binds @IntoSet fun bindDeviceStateIslandSource(impl: DeviceStateIslandSource): IslandSource

    /** Graphium Automation rule execution confirmations. */
    @Binds @IntoSet fun bindAutomationIslandSource(impl: AutomationIslandSource): IslandSource

    /** The next alarm and the USB-C port turning its data off. */
    @Binds @IntoSet fun bindUpcomingIslandSource(impl: UpcomingIslandSource): IslandSource

    /** The preview in Settings. */
    @Binds @IntoSet fun bindPreviewIslandSource(impl: PreviewIslandSource): IslandSource

    /** Fake content for the debug shell command. */
    @Binds @IntoSet fun bindDemoIslandSource(impl: DemoIslandSource): IslandSource
}
