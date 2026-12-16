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

import android.app.ActivityManager;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.util.Log;
import android.widget.Button;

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
 * Optional Quick Settings tile to switch between the Main space and System Clone space.
 * Hidden unless a System Clone exists and the user enables the tile in System Cloner settings.
 */
public class SystemClonerTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "system_cloner";
    private static final String ACTION_SYSTEM_CLONER_SETTINGS =
            "com.android.settings.action.SYSTEM_CLONER";

    @Nullable
    private ContentObserver mObserver;

    @Inject
    public SystemClonerTile(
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
    public boolean isAvailable() {
        final int cloneUserId = getCloneUserId();
        if (cloneUserId <= UserHandle.USER_SYSTEM) {
            return false;
        }
        final boolean showTile = Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.SYSTEM_CLONE_SHOW_QS_TILE, 0) != 0;
        return showTile || getCurrentTileUser() == cloneUserId;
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
            mContext.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.SYSTEM_CLONE_USER_ID),
                    false, mObserver);
            mContext.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.SYSTEM_CLONE_SHOW_QS_TILE),
                    false, mObserver);
            refreshState();
        } else if (!listening && mObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserver = null;
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(ACTION_SYSTEM_CLONER_SETTINGS);
    }

    private int getCloneUserId() {
        return Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.SYSTEM_CLONE_USER_ID, UserHandle.USER_NULL);
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        final int cloneUserId = getCloneUserId();
        if (cloneUserId <= UserHandle.USER_SYSTEM) {
            return;
        }
        final int currentUser = getCurrentTileUser();
        final int targetUser = (currentUser == cloneUserId)
                ? UserHandle.USER_SYSTEM
                : cloneUserId;
        mHandler.post(() -> {
            try {
                ActivityManager.getService().switchUser(targetUser);
            } catch (RemoteException e) {
                Log.e(TAG, "Failed to switch System Cloner space to user " + targetUser, e);
            }
        });
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_system_cloner_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        final int cloneUserId = getCloneUserId();
        final boolean inClone = cloneUserId > UserHandle.USER_SYSTEM
                && getCurrentTileUser() == cloneUserId;
        state.value = inClone;
        state.label = getTileLabel();
        // Vectors, as the tile grid can't draw the animated ic_device_switch
        state.icon = maybeLoadResourceIcon(
                inClone ? R.drawable.ic_device_switch_on : R.drawable.ic_device_switch_off);
        state.expandedAccessibilityClassName = Button.class.getName();
        state.contentDescription = state.label;
        if (cloneUserId <= UserHandle.USER_SYSTEM) {
            state.state = Tile.STATE_UNAVAILABLE;
            state.secondaryLabel = null;
        } else {
            state.state = inClone ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
            state.secondaryLabel = mContext.getString(inClone
                    ? R.string.quick_settings_system_cloner_in_clone
                    : R.string.quick_settings_system_cloner_in_main);
        }
        state.stateDescription = state.secondaryLabel;
    }
}
