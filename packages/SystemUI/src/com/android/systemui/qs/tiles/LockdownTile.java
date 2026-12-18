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
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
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
 * Quick settings tile: lockdown mode (the same as the power button double press action). Shows
 * whether it is on, and switches it. Turning it off needs the device to be unlocked.
 */
public class LockdownTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "lockdown";

    @Nullable
    private ContentObserver mObserver;

    @Inject
    public LockdownTile(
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
            mObserver = new ContentObserver(mHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshState();
                }
            };
            mContext.getContentResolver().registerContentObserver(LockdownModeState.uri(), false,
                    mObserver, UserHandle.USER_ALL);
            refreshState();
        } else if (!listening && mObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserver = null;
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Settings.ACTION_PRIVACY_SETTINGS);
    }

    private boolean isActive() {
        return LockdownModeState.isActive(mContext, getCurrentTileUser());
    }

    private void toggle() {
        mContext.sendBroadcastAsUser(new Intent(LockdownModeState.ACTION_TOGGLE),
                UserHandle.SYSTEM);
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        switchLockdown();
    }

    /** The icon and the text switch it the same way: the tile is a two target tile in looks only. */
    @Override
    protected void handleSecondaryClick(@Nullable Expandable expandable) {
        switchLockdown();
    }

    private void switchLockdown() {
        if (isActive()) {
            // turning it off restores radios and sensors: unlock first
            mActivityStarter.postQSRunnableDismissingKeyguard(() -> mHandler.post(this::toggle));
        } else {
            toggle();
        }
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_lockdown_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        state.value = isActive();
        state.label = getTileLabel();
        // An open padlock while it is off, a closed one while it is on
        state.icon = maybeLoadResourceIcon(state.value
                ? R.drawable.ic_qs_lockdown_on
                : R.drawable.ic_qs_lockdown_off);
        // Like the modes tile: the tile is glass, and only the icon is filled while it is on
        state.handlesSecondaryClick = true;
        state.expandedAccessibilityClassName = Switch.class.getName();
        state.contentDescription = state.label;
        state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        state.secondaryLabel = mContext.getString(state.value
                ? R.string.quick_settings_lockdown_on
                : R.string.quick_settings_lockdown_off);
        state.stateDescription = state.secondaryLabel;
    }
}
