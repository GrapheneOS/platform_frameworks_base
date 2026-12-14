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
import android.ext.power.BatteryChargeLimit;
import android.icu.text.NumberFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.widget.Switch;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.BootReceiver;
import com.android.systemui.animation.Expandable;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.power.ChargeModeController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;

import javax.inject.Inject;

import vendor.google.google_battery.IGoogleBattery;

/**
 * Quick settings tile: lifts the battery charge limit until the charger is unplugged, then the
 * limit is applied again.
 */
public class ChargeFullTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "charge_full";

    private final BroadcastDispatcher mBroadcastDispatcher;
    // accessed on the background (mHandler) thread only
    private boolean mBypass;
    @Nullable
    private Object mSettingObserver;

    private final BroadcastReceiver mPowerReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                if (mBypass) {
                    setBypass(false);
                }
            } else if (ChargeModeController.ACTION_BYPASS_STATE_CHANGED.equals(action)) {
                mBypass = intent.getBooleanExtra(ChargeModeController.EXTRA_BYPASS, false);
                refreshState();
            }
        }
    };

    @Inject
    public ChargeFullTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            BroadcastDispatcher broadcastDispatcher
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mBroadcastDispatcher = broadcastDispatcher;
        if (isAvailable()) {
            // registered for the whole tile lifetime: the limit has to be restored on unplug
            // even when the shade is closed
            IntentFilter filter = new IntentFilter(Intent.ACTION_POWER_DISCONNECTED);
            filter.addAction(ChargeModeController.ACTION_BYPASS_STATE_CHANGED);
            mBroadcastDispatcher.registerReceiverWithHandler(mPowerReceiver,
                    filter, mHandler,
                    UserHandle.SYSTEM, Context.RECEIVER_NOT_EXPORTED, null);
            // Observe BATTERY_CHARGE_MODE (not legacy BATTERY_CHARGE_LIMIT) so switching between
            // Full, 80% Limit, and Until Alarm updates the tile immediately.
            mSettingObserver = BatteryChargeLimit.getModeSetting().registerObserver(mContext,
                    mHandler, setting -> {
                        mBypass = false;
                        refreshState();
                    });
        }
    }

    @Override
    public boolean isAvailable() {
        return BatteryChargeLimit.isGoogleDevice();
    }

    @Override
    protected void handleDestroy() {
        if (mSettingObserver != null) {
            mBroadcastDispatcher.unregisterReceiver(mPowerReceiver);
            BatteryChargeLimit.getModeSetting().unregisterObserver(mContext, mSettingObserver);
            mSettingObserver = null;
        }
        if (mBypass) {
            setBypass(false);
        }
        super.handleDestroy();
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        if (!BatteryChargeLimit.isOptimizationEnabled(mContext)) {
            return;
        }
        setBypass(!mBypass);
    }

    private void setBypass(boolean bypass) {
        boolean limit = BatteryChargeLimit.isOptimizationEnabled(mContext);
        int policy = bypass || !limit
                ? IGoogleBattery.BatteryChargingPolicy.DEFAULT
                : BootReceiver.policyFor(BatteryChargeLimit.getMode(mContext));
        if (BootReceiver.setChargingPolicy(policy)) {
            mBypass = bypass;
        }
        refreshState();
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_charge_full_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_charge_full);
        state.expandedAccessibilityClassName = Switch.class.getName();
        state.contentDescription = state.label;
        state.value = mBypass;

        if (!BatteryChargeLimit.isOptimizationEnabled(mContext)) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = mContext.getString(
                    R.string.quick_settings_charge_full_secondary_limit_off);
        } else if (mBypass) {
            state.state = Tile.STATE_ACTIVE;
            state.secondaryLabel = mContext.getString(
                    R.string.quick_settings_charge_full_secondary_on);
        } else {
            state.state = Tile.STATE_INACTIVE;
            int mode = BatteryChargeLimit.getMode(mContext);
            if (mode == BatteryChargeLimit.MODE_UNTIL_ALARM) {
                state.secondaryLabel = mContext.getString(
                        R.string.quick_settings_charge_full_secondary_alarm);
            } else {
                state.secondaryLabel = mContext.getString(
                        R.string.quick_settings_charge_full_secondary_off,
                        NumberFormat.getPercentInstance().format(
                                BatteryChargeLimit.CHARGE_LEVEL / 100f));
            }
        }
        state.stateDescription = state.secondaryLabel;
    }
}
