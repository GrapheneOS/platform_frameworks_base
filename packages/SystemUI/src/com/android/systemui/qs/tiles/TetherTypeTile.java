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

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.TetheringManager;
import android.net.TetheringManager.TetheringRequest;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.Looper;
import android.os.UserManager;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.util.Log;
import android.widget.Switch;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.statusbar.policy.DataSaverController;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Base class for tiles that turn one type of tethering (USB, Bluetooth) on and off.
 */
public abstract class TetherTypeTile extends QSTileImpl<BooleanState> {

    private final TetheringManager mTetheringManager;
    private final UserManager mUserManager;
    private final DataSaverController mDataSaverController;
    private final BroadcastDispatcher mBroadcastDispatcher;
    private final int mTetheringType;

    // written on the background thread only
    private boolean mTetheringSupported = true;
    private List<String> mTetheredIfaces = new ArrayList<>();
    private List<String> mRegexs = new ArrayList<>();
    private boolean mStarting;
    private boolean mListening;

    private final TetheringManager.TetheringEventCallback mTetheringCallback =
            new TetheringManager.TetheringEventCallback() {
                @Override
                public void onTetheringSupported(boolean supported) {
                    mTetheringSupported = supported;
                    refreshState();
                }

                @Override
                public void onTetherableInterfaceRegexpsChanged(
                        TetheringManager.TetheringInterfaceRegexps reg) {
                    mRegexs = getRegexs(reg);
                    refreshState();
                }

                @Override
                public void onTetheredInterfacesChanged(List<String> interfaces) {
                    mTetheredIfaces = new ArrayList<>(interfaces);
                    mStarting = false;
                    refreshState();
                }
            };

    private final DataSaverController.Listener mDataSaverListener = enabled -> refreshState();

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            onStateBroadcast(intent);
            refreshState();
        }
    };

    protected TetherTypeTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            Looper backgroundLooper,
            Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            UserManager userManager,
            DataSaverController dataSaverController,
            BroadcastDispatcher broadcastDispatcher,
            int tetheringType
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mTetheringManager = mContext.getSystemService(TetheringManager.class);
        mUserManager = userManager;
        mDataSaverController = dataSaverController;
        mBroadcastDispatcher = broadcastDispatcher;
        mTetheringType = tetheringType;
    }

    /** The tetherable interface name patterns for this tethering type. */
    protected abstract List<String> getRegexs(TetheringManager.TetheringInterfaceRegexps reg);

    /** Broadcasts that change whether this tethering type can be turned on right now. */
    protected abstract IntentFilter getStateFilter();

    /** Updates the cached link state (cable connected, Bluetooth on) from a broadcast. */
    protected abstract void onStateBroadcast(Intent intent);

    /** Reads the current link state when the tile starts listening. */
    protected abstract void readInitialState();

    /** Returns null when tethering can be turned on, otherwise the reason why it can't be. */
    @Nullable
    protected abstract String getUnavailableReason();

    @Override
    public boolean isAvailable() {
        return mTetheringManager != null;
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (mListening == listening || mTetheringManager == null) {
            return;
        }
        mListening = listening;
        if (listening) {
            mTetheringManager.registerTetheringEventCallback(new HandlerExecutor(mHandler),
                    mTetheringCallback);
            mDataSaverController.addCallback(mDataSaverListener);
            mBroadcastDispatcher.registerReceiver(mReceiver, getStateFilter());
            readInitialState();
            refreshState();
        } else {
            mTetheringManager.unregisterTetheringEventCallback(mTetheringCallback);
            mDataSaverController.removeCallback(mDataSaverListener);
            mBroadcastDispatcher.unregisterReceiver(mReceiver);
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Settings.ACTION_TETHER_SETTINGS);
    }

    private boolean isTethered() {
        for (String iface : mTetheredIfaces) {
            for (String regex : mRegexs) {
                if (Pattern.matches(regex, iface)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isAdmin() {
        return mUserManager.isUserAdmin(getCurrentTileUser());
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        if (mTetheringManager == null || !isAdmin()) {
            return;
        }
        if (isTethered()) {
            mTetheringManager.stopTethering(mTetheringType);
            return;
        }
        if (getUnavailableReason() != null) {
            return;
        }
        mActivityStarter.postQSRunnableDismissingKeyguard(() -> mHandler.post(() -> {
            mStarting = true;
            refreshState();
            mTetheringManager.startTethering(new TetheringRequest.Builder(mTetheringType)
                            .setShouldShowEntitlementUi(false).build(),
                    new HandlerExecutor(mHandler),
                    new TetheringManager.StartTetheringCallback() {
                        @Override
                        public void onTetheringFailed(int error) {
                            Log.w(TAG, "tethering type " + mTetheringType + " failed: " + error);
                            mStarting = false;
                            refreshState();
                        }
                    });
        }));
    }

    @Nullable
    private String getSecondaryUnavailableReason() {
        if (!isAdmin()) {
            return mContext.getString(com.android.systemui.res.R.string.quick_settings_owner_only);
        }
        if (mDataSaverController.isDataSaverEnabled()) {
            return mContext.getString(
                    com.android.systemui.res.R.string.quick_settings_tether_secondary_data_saver);
        }
        return getUnavailableReason();
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        checkIfRestrictionEnforcedByAdminOnly(state, UserManager.DISALLOW_CONFIG_TETHERING);

        boolean tethered = isTethered();
        state.value = tethered || mStarting;
        state.isTransient = mStarting && !tethered;
        state.label = getTileLabel();
        state.expandedAccessibilityClassName = Switch.class.getName();
        state.contentDescription = state.label;

        String reason = tethered ? null : getSecondaryUnavailableReason();
        if (!mTetheringSupported || mRegexs.isEmpty()) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = null;
        } else if (reason != null) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = reason;
        } else {
            state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
            state.secondaryLabel = null;
        }
        state.stateDescription = state.secondaryLabel;
    }
}
