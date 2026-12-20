package com.android.systemui.cocoon.data.source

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

/** Cocoon owns a separate session of the shared event source. */
@SysUISingleton
class ConnectivityCocoonManager @Inject constructor(
    @Application applicationScope: CoroutineScope,
    @Background backgroundDispatcher: CoroutineDispatcher,
    bluetoothController: BluetoothController,
    hotspotController: HotspotController,
    vpnInteractor: VpnInteractor,
    @Application context: Context,
) :
    com.android.systemui.cocoon.events.data.source.ConnectivityCocoonManager(
        applicationScope, backgroundDispatcher, bluetoothController, hotspotController, vpnInteractor,
        context,
    )
