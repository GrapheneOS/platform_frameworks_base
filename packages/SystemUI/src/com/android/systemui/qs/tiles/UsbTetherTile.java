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

import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbManager;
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

/** Quick settings tile: USB tethering. */
public class UsbTetherTile extends TetherTypeTile {

    public static final String TILE_SPEC = "usb_tether";

    private volatile boolean mUsbConnected;

    @Inject
    public UsbTetherTile(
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
                dataSaverController, broadcastDispatcher, TetheringManager.TETHERING_USB);
    }

    @Override
    protected List<String> getRegexs(TetheringManager.TetheringInterfaceRegexps reg) {
        return reg.getTetherableUsbRegexs();
    }

    @Override
    protected IntentFilter getStateFilter() {
        return new IntentFilter(UsbManager.ACTION_USB_STATE);
    }

    @Override
    protected void onStateBroadcast(Intent intent) {
        mUsbConnected = intent.getBooleanExtra(UsbManager.USB_CONNECTED, false);
    }

    @Override
    protected void readInitialState() {
        // ACTION_USB_STATE is sticky
        Intent sticky = mContext.registerReceiver(null, getStateFilter());
        if (sticky != null) {
            onStateBroadcast(sticky);
        }
    }

    @Nullable
    @Override
    protected String getUnavailableReason() {
        return mUsbConnected ? null
                : mContext.getString(R.string.quick_settings_tether_secondary_no_usb);
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_usb_tether_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        super.handleUpdateState(state, arg);
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_usb);
    }
}
