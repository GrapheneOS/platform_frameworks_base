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
import android.ext.settings.ExtSettings;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.widget.Switch;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;

import javax.inject.Inject;

/**
 * Quick settings tile: "Sensors off". When active, apps can't use sensors that are protected by
 * the Sensors permission (accelerometer, gyroscope, etc.). Turning sensors back on requires
 * unlocking.
 */
public class SensorsOffTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "sensors_off";

    @Nullable
    private Object mObserver;

    @Inject
    public SensorsOffTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (listening && mObserver == null) {
            mObserver = ExtSettings.OTHER_SENSORS_OFF.registerObserver(mContext, mHandler,
                    setting -> refreshState());
            refreshState();
        } else if (!listening && mObserver != null) {
            ExtSettings.OTHER_SENSORS_OFF.unregisterObserver(mContext, mObserver);
            mObserver = null;
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Settings.ACTION_PRIVACY_SETTINGS);
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        boolean off = ExtSettings.OTHER_SENSORS_OFF.get(mContext);
        if (off) {
            // turning sensors back on needs the device to be unlocked
            mActivityStarter.postQSRunnableDismissingKeyguard(() ->
                    mHandler.post(() -> {
                        ExtSettings.OTHER_SENSORS_OFF.put(mContext, false);
                        refreshState();
                    }));
        } else {
            ExtSettings.OTHER_SENSORS_OFF.put(mContext, true);
            refreshState();
        }
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_sensors_off_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        state.value = ExtSettings.OTHER_SENSORS_OFF.get(mContext);
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_sensors_off);
        state.expandedAccessibilityClassName = Switch.class.getName();
        state.contentDescription = state.label;
        state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        state.secondaryLabel = mContext.getString(state.value
                ? R.string.quick_settings_sensors_off_secondary_on
                : R.string.quick_settings_sensors_off_secondary_off);
        state.stateDescription = state.secondaryLabel;
    }
}
