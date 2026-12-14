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
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.Looper;
import android.os.UserManager;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.State;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;

import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;

/**
 * Quick settings tile: shows which SIM is used for mobile data and switches to the next active SIM
 * on click. Mobile data stays on if it was on for the previous SIM.
 */
public class DataSimTile extends QSTileImpl<State> {

    public static final String TILE_SPEC = "data_sim";

    @Nullable
    private final SubscriptionManager mSubscriptionManager;
    @Nullable
    private final TelephonyManager mTelephonyManager;
    private final UserManager mUserManager;
    private final BroadcastDispatcher mBroadcastDispatcher;
    private boolean mListening;

    private final SubscriptionManager.OnSubscriptionsChangedListener mSubscriptionsListener =
            new SubscriptionManager.OnSubscriptionsChangedListener() {
                @Override
                public void onSubscriptionsChanged() {
                    refreshState();
                }
            };

    private final BroadcastReceiver mDefaultDataReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshState();
        }
    };

    @Inject
    public DataSimTile(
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
            BroadcastDispatcher broadcastDispatcher
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mSubscriptionManager = mContext.getSystemService(SubscriptionManager.class);
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mUserManager = userManager;
        mBroadcastDispatcher = broadcastDispatcher;
    }

    @Override
    public boolean isAvailable() {
        return mSubscriptionManager != null && mTelephonyManager != null
                && mTelephonyManager.isDataCapable()
                && mTelephonyManager.getSupportedModemCount() > 1;
    }

    @Override
    public State newTileState() {
        return new State();
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (mListening == listening || mSubscriptionManager == null) {
            return;
        }
        mListening = listening;
        if (listening) {
            mSubscriptionManager.addOnSubscriptionsChangedListener(new HandlerExecutor(mHandler),
                    mSubscriptionsListener);
            mBroadcastDispatcher.registerReceiver(mDefaultDataReceiver, new IntentFilter(
                    TelephonyManager.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED));
            refreshState();
        } else {
            mSubscriptionManager.removeOnSubscriptionsChangedListener(mSubscriptionsListener);
            mBroadcastDispatcher.unregisterReceiver(mDefaultDataReceiver);
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Settings.ACTION_MANAGE_ALL_SIM_PROFILES_SETTINGS);
    }

    private List<SubscriptionInfo> getActiveSubs() {
        List<SubscriptionInfo> subs = mSubscriptionManager == null ? null
                : mSubscriptionManager.getActiveSubscriptionInfoList();
        return subs != null ? subs : new ArrayList<>();
    }

    private boolean isAdmin() {
        return mUserManager.isUserAdmin(getCurrentTileUser());
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        if (!isAdmin() || getActiveSubs().size() < 2) {
            return;
        }
        mActivityStarter.postQSRunnableDismissingKeyguard(() -> mHandler.post(this::switchDataSim));
    }

    private void switchDataSim() {
        List<SubscriptionInfo> subs = getActiveSubs();
        if (subs.size() < 2 || mTelephonyManager == null) {
            return;
        }
        int current = SubscriptionManager.getDefaultDataSubscriptionId();
        int index = 0;
        for (int i = 0; i < subs.size(); i++) {
            if (subs.get(i).getSubscriptionId() == current) {
                index = i + 1;
                break;
            }
        }
        int next = subs.get(index % subs.size()).getSubscriptionId();
        try {
            boolean dataWasEnabled = SubscriptionManager.isValidSubscriptionId(current)
                    && mTelephonyManager.createForSubscriptionId(current).isDataEnabledForReason(
                            TelephonyManager.DATA_ENABLED_REASON_USER);
            mSubscriptionManager.setDefaultDataSubId(next);
            if (dataWasEnabled) {
                mTelephonyManager.createForSubscriptionId(next).setDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_USER, true);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "unable to switch data SIM to subId " + next, e);
        }
        refreshState();
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_data_sim_label);
    }

    @Override
    protected void handleUpdateState(State state, Object arg) {
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_shade_sim_card);
        state.contentDescription = state.label;

        List<SubscriptionInfo> subs = getActiveSubs();
        int current = SubscriptionManager.getDefaultDataSubscriptionId();
        CharSequence currentName = null;
        for (SubscriptionInfo sub : subs) {
            if (sub.getSubscriptionId() == current) {
                currentName = sub.getDisplayName();
                break;
            }
        }

        if (!isAdmin()) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = mContext.getString(R.string.quick_settings_owner_only);
        } else if (subs.isEmpty()) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = mContext.getString(
                    R.string.quick_settings_data_sim_secondary_none);
        } else if (subs.size() < 2) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = currentName != null ? currentName : mContext.getString(
                    R.string.quick_settings_data_sim_secondary_single);
        } else {
            state.state = Tile.STATE_ACTIVE;
            state.secondaryLabel = currentName;
        }
        state.stateDescription = state.secondaryLabel;
    }
}
