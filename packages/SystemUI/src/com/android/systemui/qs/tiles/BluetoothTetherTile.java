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
package com.android.systemui.qs.tiles;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.TetheringManager;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.res.R;
import com.android.systemui.statusbar.policy.DataSaverController;

import java.util.List;

import javax.inject.Inject;

/** Quick settings tile: Bluetooth tethering. */
public class BluetoothTetherTile extends TetherTypeTile {

    public static final String TILE_SPEC = "bt_tether";

    private volatile boolean mBluetoothOn;

    @Inject
    public BluetoothTetherTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            UserManager userManager,
            DataSaverController dataSaverController,
            BroadcastDispatcher broadcastDispatcher
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger, userManager,
                dataSaverController, broadcastDispatcher, TetheringManager.TETHERING_BLUETOOTH);
    }

    @Nullable
    private BluetoothAdapter getAdapter() {
        BluetoothManager bm = mContext.getSystemService(BluetoothManager.class);
        return bm != null ? bm.getAdapter() : null;
    }

    @Override
    public boolean isAvailable() {
        return super.isAvailable() && getAdapter() != null;
    }

    @Override
    protected List<String> getRegexs(TetheringManager.TetheringInterfaceRegexps reg) {
        return reg.getTetherableBluetoothRegexs();
    }

    @Override
    protected IntentFilter getStateFilter() {
        return new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
    }

    @Override
    protected void onStateBroadcast(Intent intent) {
        mBluetoothOn = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                == BluetoothAdapter.STATE_ON;
    }

    @Override
    protected void readInitialState() {
        BluetoothAdapter adapter = getAdapter();
        mBluetoothOn = adapter != null && adapter.isEnabled();
    }

    @Nullable
    @Override
    protected String getUnavailableReason() {
        return mBluetoothOn ? null
                : mContext.getString(R.string.quick_settings_tether_secondary_bluetooth_off);
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_bluetooth_tether_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        super.handleUpdateState(state, arg);
        state.icon = maybeLoadResourceIcon(state.value
                ? R.drawable.qs_bluetooth_icon_on : R.drawable.qs_bluetooth_icon_off);
    }
}
