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
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.quicksettings.Tile;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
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
import com.android.systemui.statusbar.phone.SystemUIDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.inject.Inject;

/**
 * Quick settings tile: wake lock indicator. Shows how many apps currently keep the device awake
 * with a wake lock, and lists them on click. Refreshed every few seconds while visible.
 */
public class WakeLocksTile extends QSTileImpl<State> {

    public static final String TILE_SPEC = "wake_locks";

    private static final long REFRESH_INTERVAL_MS = 15000;

    @Nullable
    private final PowerManager mPowerManager;
    private final SystemUIDialog.Factory mSystemUIDialogFactory;
    private boolean mListening;
    // accessed on the background (mHandler) thread
    private String[] mPackages = new String[0];

    private final Runnable mRefresher = new Runnable() {
        @Override
        public void run() {
            refreshState();
            if (mListening) {
                mHandler.postDelayed(this, REFRESH_INTERVAL_MS);
            }
        }
    };

    @Inject
    public WakeLocksTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            SystemUIDialog.Factory systemUIDialogFactory
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mPowerManager = mContext.getSystemService(PowerManager.class);
        mSystemUIDialogFactory = systemUIDialogFactory;
    }

    @Override
    public boolean isAvailable() {
        return mPowerManager != null;
    }

    @Override
    public State newTileState() {
        return new State();
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (mListening == listening) {
            return;
        }
        mListening = listening;
        mHandler.removeCallbacks(mRefresher);
        if (listening) {
            mHandler.post(mRefresher);
        }
    }

    @Override
    public Intent getLongClickIntent() {
        return new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
    }

    private String[] queryPackages() {
        if (mPowerManager == null) {
            return new String[0];
        }
        try {
            String[] res = mPowerManager.getActiveWakeLockPackages();
            Arrays.sort(res);
            return res;
        } catch (RuntimeException e) {
            Log.e(TAG, "unable to get wake lock holders", e);
            return new String[0];
        }
    }

    private CharSequence getAppLabel(String pkg) {
        PackageManager pm = mContext.getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfoAsUser(pkg, 0, getCurrentTileUser());
            return ai.loadLabel(pm);
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        String[] packages = queryPackages();
        List<CharSequence> labels = new ArrayList<>(packages.length);
        for (String pkg : packages) {
            labels.add(getAppLabel(pkg));
        }
        // dialogs must be created and shown on the main thread
        mUiHandler.post(() -> {
            SystemUIDialog dialog = mSystemUIDialogFactory.create();
            dialog.setTitle(R.string.quick_settings_wake_locks_dialog_title);
            if (labels.isEmpty()) {
                dialog.setMessage(R.string.quick_settings_wake_locks_none);
            } else {
                var sb = new StringBuilder();
                for (CharSequence label : labels) {
                    if (sb.length() != 0) {
                        sb.append('\n');
                    }
                    sb.append("• ").append(label);
                }
                dialog.setMessage(sb.toString());
            }
            dialog.setPositiveButton(android.R.string.ok, null);
            dialog.setShowForAllUsers(true);
            dialog.show();
        });
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_wake_locks_label);
    }

    @Override
    protected void handleUpdateState(State state, Object arg) {
        mPackages = queryPackages();
        int count = mPackages.length;
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_wake_locks);
        state.state = count > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        state.secondaryLabel = count > 0
                ? mContext.getResources().getQuantityString(
                        R.plurals.quick_settings_wake_locks_count, count, count)
                : mContext.getString(R.string.quick_settings_wake_locks_none_short);
        state.contentDescription = state.label;
        state.stateDescription = state.secondaryLabel;
    }
}
