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
 * Graphium Glass: Frosted look. Only one of Frosted / Clear can be on; turning one on turns the other
 * off, and both off is the normal solid look. Shares the stored value with Settings.
 */
public class FrostedTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "glass_frosted";

    private static final String KEY = "graphium_glass_style";
    private static final int STYLE_OFF = 0;
    private static final int STYLE = 2;
    private static final int STYLE_DEFAULT = 2;

    private final ContentObserver mObserver;
    private boolean mObserving;

    @Inject
    public FrostedTile(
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
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                refreshState();
            }
        };
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (listening && !mObserving) {
            mContext.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(KEY), false, mObserver);
            mObserving = true;
            refreshState();
        } else if (!listening && mObserving) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserving = false;
        }
    }

    private int style() {
        return Settings.Global.getInt(mContext.getContentResolver(), KEY, STYLE_DEFAULT);
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent("com.android.settings.GRAPHIUM_GLASS_SETTINGS");
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        Settings.Global.putInt(mContext.getContentResolver(), KEY,
                style() == STYLE ? STYLE_OFF : STYLE);
        refreshState();
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_glass_frosted_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        state.value = style() == STYLE;
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_glass_frosted);
        state.expandedAccessibilityClassName = Switch.class.getName();
        state.contentDescription = state.label;
        state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        state.secondaryLabel = mContext.getString(state.value
                ? R.string.quick_settings_glass_on
                : R.string.quick_settings_glass_off);
        state.stateDescription = state.secondaryLabel;
    }
}
