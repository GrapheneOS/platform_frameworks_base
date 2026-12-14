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

package com.android.systemui.statusbar.policy;

import android.content.Context;
import android.graphics.Rect;
import android.database.ContentObserver;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.AttributeSet;
import android.widget.TextView;

import com.android.systemui.Dependency;
import com.android.systemui.plugins.DarkIconDispatcher;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The internet speed indicator in the status bar: the download speed over the upload speed, in
 * KB/s below 1 MB/s and in MB/s above. It is shown when the secure setting
 * {@link #SETTING} is 1 and counts all traffic of the device (not only of one app).
 */
public class NetworkSpeedView extends TextView implements DarkIconDispatcher.DarkReceiver {

    /** Secure setting, 1 to show the indicator. Also used by Settings. */
    public static final String SETTING = "status_bar_network_speed";

    private static final long INTERVAL_MS = 1000;
    private static final long KB = 1024;
    private static final long MB = 1024 * 1024;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            updateEnabled();
        }
    };
    private final Runnable mSample = this::sample;

    private boolean mAttached;
    private boolean mEnabled;
    private boolean mShown;
    private boolean mSampling;
    private long mLastRx;
    private long mLastTx;
    private long mLastTime;

    public NetworkSpeedView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setText(format(0, 0));
        setVisibility(GONE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAttached = true;
        // Follow the status bar icons: dark on a light background, light on a dark one.
        Dependency.get(DarkIconDispatcher.class).addDarkReceiver(this);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(SETTING), false, mObserver, UserHandle.USER_ALL);
        updateEnabled();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mAttached = false;
        Dependency.get(DarkIconDispatcher.class).removeDarkReceiver(this);
        mContext.getContentResolver().unregisterContentObserver(mObserver);
        updateSampling();
    }

    @Override
    public void onDarkChanged(ArrayList<Rect> areas, float darkIntensity, int tint) {
        setTextColor(DarkIconDispatcher.getTint(areas, this, tint));
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        mShown = isVisible;
        updateSampling();
    }

    private void updateEnabled() {
        mEnabled = Settings.Secure.getIntForUser(mContext.getContentResolver(), SETTING, 0,
                UserHandle.USER_CURRENT) != 0;
        setVisibility(mEnabled ? VISIBLE : GONE);
        updateSampling();
    }

    /** Samples only while the indicator is enabled and on screen. */
    private void updateSampling() {
        final boolean shouldSample = mAttached && mEnabled && mShown;
        if (shouldSample == mSampling) {
            return;
        }
        mSampling = shouldSample;
        mHandler.removeCallbacks(mSample);
        if (shouldSample) {
            mLastRx = TrafficStats.getTotalRxBytes();
            mLastTx = TrafficStats.getTotalTxBytes();
            mLastTime = SystemClock.elapsedRealtime();
            mHandler.postDelayed(mSample, INTERVAL_MS);
        }
    }

    private void sample() {
        if (!mSampling) {
            return;
        }
        final long rx = TrafficStats.getTotalRxBytes();
        final long tx = TrafficStats.getTotalTxBytes();
        final long now = SystemClock.elapsedRealtime();
        final long elapsed = Math.max(1, now - mLastTime);
        // The counters can be unsupported (-1) or reset when an interface goes away.
        final long down = rx >= mLastRx && mLastRx >= 0 ? (rx - mLastRx) * 1000 / elapsed : 0;
        final long up = tx >= mLastTx && mLastTx >= 0 ? (tx - mLastTx) * 1000 / elapsed : 0;
        mLastRx = rx;
        mLastTx = tx;
        mLastTime = now;
        setText(format(down, up));
        mHandler.postDelayed(mSample, INTERVAL_MS);
    }

    /** "↓ 1.2 MB/s" over "↑ 340 KB/s". Speeds are in bytes per second. */
    static String format(long downBytesPerSec, long upBytesPerSec) {
        return "↓ " + formatSpeed(downBytesPerSec) + "\n↑ " + formatSpeed(upBytesPerSec);
    }

    /** KB/s without decimals below 1 MB/s, MB/s with one decimal from there. */
    static String formatSpeed(long bytesPerSec) {
        if (bytesPerSec >= MB) {
            return String.format(Locale.getDefault(), "%.1f MB/s", bytesPerSec / (double) MB);
        }
        return String.format(Locale.getDefault(), "%d KB/s", bytesPerSec / KB);
    }
}
