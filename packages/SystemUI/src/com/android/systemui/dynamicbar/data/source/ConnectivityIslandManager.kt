package com.android.systemui.dynamicbar.data.source

import android.content.Context
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.statusbar.policy.BluetoothController
import com.android.systemui.statusbar.policy.HotspotController
import com.android.systemui.statusbar.policy.vpn.domain.interactor.VpnInteractor
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/** DynamicBar owns a separate session of the shared event source. */
@SysUISingleton
class ConnectivityIslandManager @Inject constructor(
    @Application applicationScope: CoroutineScope,
    @Background backgroundDispatcher: CoroutineDispatcher,
    bluetoothController: BluetoothController,
    hotspotController: HotspotController,
    vpnInteractor: VpnInteractor,
    @Application context: Context,
) :
    com.android.systemui.dynamicbar.events.data.source.ConnectivityIslandManager(
        applicationScope, backgroundDispatcher, bluetoothController, hotspotController, vpnInteractor,
        context,
    )
