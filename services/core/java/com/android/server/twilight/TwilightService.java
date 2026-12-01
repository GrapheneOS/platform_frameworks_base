/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.server.twilight;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.icu.util.Calendar;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.ArrayMap;
import android.util.Slog;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.server.SystemService;

import com.ibm.icu.impl.CalendarAstronomer;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Figures out whether it's twilight time based on the user's location.
 * <p>
 * Used by the UI mode manager and other components to adjust night mode
 * effects based on sunrise and sunset.
 */
public final class TwilightService extends SystemService
        implements AlarmManager.OnAlarmListener, Handler.Callback, LocationListener {

    private static final String TAG = "TwilightService";
    private static final String ATTRIBUTION_TAG = "TwilightService";
    private static final boolean DEBUG = false;

    private static final int MSG_START_LISTENING = 1;
    private static final int MSG_STOP_LISTENING = 2;
    private static final int MSG_RETRY_ONE_SHOT = 3;

    private static final long STALE_LOCATION_MS = TimeUnit.HOURS.toMillis(12);
    private static final long STALE_LOCATION_NANOS = TimeUnit.HOURS.toNanos(12);
    private static final long MIN_ONE_SHOT_INTERVAL_MS = TimeUnit.MINUTES.toMillis(15);
    private static final long RETRY_ONE_SHOT_DELAY_MS = TimeUnit.MINUTES.toMillis(15);
    private static final long FALLBACK_ALARM_DELAY_MS = TimeUnit.HOURS.toMillis(1);

    @GuardedBy("mListeners")
    private final ArrayMap<TwilightListener, Handler> mListeners = new ArrayMap<>();

    private final Handler mHandler;
    private final LocationListener mPassiveLocationListener = this::onLocationChanged;

    protected AlarmManager mAlarmManager;
    @VisibleForTesting
    protected LocationManager mLocationManager;

    private boolean mBootCompleted;
    private boolean mHasListeners;
    private boolean mListening;
    private boolean mNetworkListenerRegistered;
    private boolean mAwaitingInitialFix;

    private BroadcastReceiver mTimeChangedReceiver;
    private BroadcastReceiver mProviderStateReceiver;
    private CancellationSignal mCurrentLocationSignal;
    private String mCurrentLocationProvider;
    private long mLastOneShotAttemptElapsedMs = Long.MIN_VALUE;
    protected Location mLastLocation;

    @GuardedBy("mListeners")
    protected TwilightState mLastTwilightState;

    public TwilightService(Context context) {
        super(context.createAttributionContext(ATTRIBUTION_TAG));
        mHandler = new Handler(Looper.getMainLooper(), this);
    }

    @Override
    public void onStart() {
        publishLocalService(TwilightManager.class, new TwilightManager() {
            @Override
            public void registerListener(@NonNull TwilightListener listener,
                    @NonNull Handler handler) {
                synchronized (mListeners) {
                    final boolean wasEmpty = mListeners.isEmpty();
                    mListeners.put(listener, handler);

                    if (wasEmpty && !mListeners.isEmpty()) {
                        mHandler.sendEmptyMessage(MSG_START_LISTENING);
                    }
                }
            }

            @Override
            public void unregisterListener(@NonNull TwilightListener listener) {
                synchronized (mListeners) {
                    final boolean wasEmpty = mListeners.isEmpty();
                    mListeners.remove(listener);

                    if (!wasEmpty && mListeners.isEmpty()) {
                        mHandler.sendEmptyMessage(MSG_STOP_LISTENING);
                    }
                }
            }

            @Override
            public TwilightState getLastTwilightState() {
                synchronized (mListeners) {
                    return mLastTwilightState;
                }
            }
        });
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase == PHASE_BOOT_COMPLETED) {
            final Context c = getContext();
            mAlarmManager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            mLocationManager = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);

            mBootCompleted = true;
            if (mHasListeners) {
                startListening();
            }
        }
    }

    @Override
    public boolean handleMessage(Message msg) {
        switch (msg.what) {
            case MSG_START_LISTENING:
                if (!mHasListeners) {
                    mHasListeners = true;
                    if (mBootCompleted) {
                        startListening();
                    }
                }
                return true;
            case MSG_STOP_LISTENING:
                if (mHasListeners) {
                    mHasListeners = false;
                    if (mBootCompleted) {
                        stopListening();
                    }
                }
                return true;
            case MSG_RETRY_ONE_SHOT:
                if (mListening && (mAwaitingInitialFix || getBestKnownLocation() == null)) {
                    requestOneShotLocation(false /* force */);
                }
                return true;
        }
        return false;
    }

    @VisibleForTesting
    void startListening() {
        Slog.d(TAG, "startListening");
        mListening = true;

        // Listen directly to NETWORK_PROVIDER (not FUSED_PROVIDER, which falls back to repeating
        // GNSS when no network provider is registered) plus PASSIVE_PROVIDER to receive fixes
        // obtained by other clients without keeping GNSS continuously active.
        if (mLocationManager.hasProvider(LocationManager.NETWORK_PROVIDER)) {
            final LocationRequest networkRequest =
                    new LocationRequest.Builder(TimeUnit.HOURS.toMillis(1))
                            .setMinUpdateIntervalMillis(TimeUnit.MINUTES.toMillis(10))
                            .setQuality(LocationRequest.QUALITY_LOW_POWER)
                            .build();
            mLocationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, networkRequest,
                    getContext().getMainExecutor(), this);
            mNetworkListenerRegistered = true;
        }

        final LocationRequest passiveRequest =
                new LocationRequest.Builder(LocationRequest.PASSIVE_INTERVAL)
                        .setMinUpdateIntervalMillis(TimeUnit.MINUTES.toMillis(10))
                        .build();
        mLocationManager.requestLocationUpdates(
                LocationManager.PASSIVE_PROVIDER, passiveRequest, getContext().getMainExecutor(),
                mPassiveLocationListener);

        // Request the device's location immediately if a previous location isn't available.
        final Location initialLocation = getBestKnownLocation();
        if (initialLocation == null) {
            mAwaitingInitialFix = true;
            requestOneShotLocation(true /* force */);
        } else {
            mLastLocation = initialLocation;
            mAwaitingInitialFix = false;
        }

        // Update whenever the system clock is changed.
        if (mTimeChangedReceiver == null) {
            mTimeChangedReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    Slog.d(TAG, "onReceive: " + intent);
                    if (Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
                        requestOneShotLocation(true /* force */);
                    }
                    updateTwilightState();
                }
            };

            final IntentFilter intentFilter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
            intentFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            getContext().registerReceiver(mTimeChangedReceiver, intentFilter);
        }

        if (mProviderStateReceiver == null && hasInteractAcrossUsersFull()) {
            mProviderStateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!mListening) {
                        return;
                    }
                    if (mCurrentLocationSignal != null && mCurrentLocationProvider != null
                            && !isProviderEnabledForCurrentUser(mCurrentLocationProvider)) {
                        cancelCurrentLocationRequest();
                    }
                    if (mAwaitingInitialFix || getBestKnownLocation() == null) {
                        requestOneShotLocation(false /* force */);
                    }
                }
            };
            final IntentFilter providerFilter = new IntentFilter();
            providerFilter.addAction(LocationManager.PROVIDERS_CHANGED_ACTION);
            providerFilter.addAction(Intent.ACTION_USER_SWITCHED);
            getContext().registerReceiverForAllUsers(
                    mProviderStateReceiver, providerFilter, null, mHandler);
        }

        // Force an update now that we have listeners registered.
        updateTwilightState();
    }

    @VisibleForTesting
    void stopListening() {
        Slog.d(TAG, "stopListening");
        mListening = false;
        mAwaitingInitialFix = false;
        mHandler.removeMessages(MSG_RETRY_ONE_SHOT);
        cancelCurrentLocationRequest();
        mLastOneShotAttemptElapsedMs = Long.MIN_VALUE;

        if (mTimeChangedReceiver != null) {
            getContext().unregisterReceiver(mTimeChangedReceiver);
            mTimeChangedReceiver = null;
        }

        if (mProviderStateReceiver != null) {
            getContext().unregisterReceiver(mProviderStateReceiver);
            mProviderStateReceiver = null;
        }

        if (mLastTwilightState != null) {
            mAlarmManager.cancel(this);
        }

        if (mNetworkListenerRegistered) {
            mLocationManager.removeUpdates(this);
            mNetworkListenerRegistered = false;
        }
        mLocationManager.removeUpdates(mPassiveLocationListener);
        mLastLocation = null;
    }

    private boolean hasInteractAcrossUsersFull() {
        return getContext().checkSelfPermission(Manifest.permission.INTERACT_ACROSS_USERS_FULL)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isProviderEnabledForCurrentUser(String provider) {
        if (hasInteractAcrossUsersFull()) {
            return mLocationManager.isProviderEnabledForUser(provider, UserHandle.CURRENT);
        }
        return mLocationManager.isProviderEnabled(provider);
    }

    @Nullable
    private Location getBestKnownLocation() {
        if (mLastLocation != null) {
            return mLastLocation;
        }
        final Location fused = mLocationManager.getLastLocation();
        final Location passive =
                mLocationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
        if (fused == null) {
            return passive;
        }
        if (passive == null) {
            return fused;
        }
        return isOlderLocation(fused, passive) ? passive : fused;
    }

    private void cancelCurrentLocationRequest() {
        if (mCurrentLocationSignal != null) {
            mCurrentLocationSignal.cancel();
            mCurrentLocationSignal = null;
        }
        mCurrentLocationProvider = null;
    }

    @VisibleForTesting
    boolean hasPendingOneShotRetry() {
        return mHandler.hasMessages(MSG_RETRY_ONE_SHOT);
    }

    private void scheduleRetryIfUnresolved() {
        if (mListening && (mAwaitingInitialFix || getBestKnownLocation() == null)
                && !mHandler.hasMessages(MSG_RETRY_ONE_SHOT)) {
            mHandler.sendEmptyMessageDelayed(MSG_RETRY_ONE_SHOT, RETRY_ONE_SHOT_DELAY_MS);
        }
    }

    private void requestOneShotLocation(boolean force) {
        if (!mListening) {
            return;
        }
        final boolean networkEnabled =
                isProviderEnabledForCurrentUser(LocationManager.NETWORK_PROVIDER);
        final boolean gpsEnabled =
                isProviderEnabledForCurrentUser(LocationManager.GPS_PROVIDER);
        if (!networkEnabled && !gpsEnabled) {
            mHandler.removeMessages(MSG_RETRY_ONE_SHOT);
            cancelCurrentLocationRequest();
            return;
        }
        final long nowElapsedMs = SystemClock.elapsedRealtime();
        if (!force) {
            if (mCurrentLocationSignal != null) {
                return;
            }
            if (mLastOneShotAttemptElapsedMs != Long.MIN_VALUE) {
                final long elapsedMs = nowElapsedMs - mLastOneShotAttemptElapsedMs;
                if (elapsedMs < MIN_ONE_SHOT_INTERVAL_MS) {
                    if ((mAwaitingInitialFix || getBestKnownLocation() == null)
                            && !mHandler.hasMessages(MSG_RETRY_ONE_SHOT)) {
                        mHandler.sendEmptyMessageDelayed(
                                MSG_RETRY_ONE_SHOT, MIN_ONE_SHOT_INTERVAL_MS - elapsedMs);
                    }
                    return;
                }
            }
        }
        mHandler.removeMessages(MSG_RETRY_ONE_SHOT);
        cancelCurrentLocationRequest();
        mLastOneShotAttemptElapsedMs = nowElapsedMs;
        final CancellationSignal signal = new CancellationSignal();
        mCurrentLocationSignal = signal;
        if (networkEnabled) {
            mCurrentLocationProvider = LocationManager.NETWORK_PROVIDER;
            mLocationManager.getCurrentLocation(
                    LocationManager.NETWORK_PROVIDER, signal, getContext().getMainExecutor(),
                    location -> {
                        if (signal.isCanceled() || !mListening
                                || signal != mCurrentLocationSignal) {
                            return;
                        }
                        if (location != null && !isLocationStale(location)) {
                            mCurrentLocationSignal = null;
                            mCurrentLocationProvider = null;
                            onLocationChanged(location);
                        } else {
                            if (location != null) {
                                onLocationChanged(location);
                            }
                            if (isProviderEnabledForCurrentUser(LocationManager.GPS_PROVIDER)) {
                                requestOneShotGpsLocation(signal);
                            } else {
                                mCurrentLocationSignal = null;
                                mCurrentLocationProvider = null;
                                scheduleRetryIfUnresolved();
                            }
                        }
                    });
        } else {
            requestOneShotGpsLocation(signal);
        }
    }

    private void requestOneShotGpsLocation(CancellationSignal signal) {
        mCurrentLocationProvider = LocationManager.GPS_PROVIDER;
        mLocationManager.getCurrentLocation(
                LocationManager.GPS_PROVIDER, signal, getContext().getMainExecutor(),
                location -> {
                    if (signal.isCanceled() || !mListening || signal != mCurrentLocationSignal) {
                        return;
                    }
                    mCurrentLocationSignal = null;
                    mCurrentLocationProvider = null;
                    if (location != null) {
                        onLocationChanged(location);
                    }
                    if (location == null || isLocationStale(location)) {
                        scheduleRetryIfUnresolved();
                    }
                });
    }

    private static boolean isLocationStale(@Nullable Location location) {
        if (location == null) {
            return true;
        }
        final long elapsedNanos = location.getElapsedRealtimeNanos();
        if (elapsedNanos > 0) {
            return SystemClock.elapsedRealtimeNanos() - elapsedNanos >= STALE_LOCATION_NANOS;
        }
        final long timeMs = location.getTime();
        if (timeMs > 0) {
            return Math.abs(System.currentTimeMillis() - timeMs) >= STALE_LOCATION_MS;
        }
        return false;
    }

    private static boolean isOlderLocation(@NonNull Location candidate,
            @NonNull Location current) {
        final long candidateElapsed = candidate.getElapsedRealtimeNanos();
        final long currentElapsed = current.getElapsedRealtimeNanos();
        if (candidateElapsed > 0 && currentElapsed > 0) {
            return candidateElapsed < currentElapsed;
        }
        final long candidateTime = candidate.getTime();
        final long currentTime = current.getTime();
        if (candidateTime > 0 && currentTime > 0) {
            return candidateTime < currentTime;
        }
        return false;
    }

    private void updateTwilightState() {
        // Calculate the twilight state based on the current time and location.
        final long currentTimeMillis = System.currentTimeMillis();
        final Location location = getBestKnownLocation();
        final TwilightState state = calculateTwilightState(location, currentTimeMillis);
        if (DEBUG) {
            Slog.d(TAG, "updateTwilightState: " + state);
        }

        // Notify listeners if the state has changed.
        synchronized (mListeners) {
            if (!Objects.equals(mLastTwilightState, state)) {
                mLastTwilightState = state;

                for (int i = mListeners.size() - 1; i >= 0; --i) {
                    final TwilightListener listener = mListeners.keyAt(i);
                    final Handler handler = mListeners.valueAt(i);
                    handler.post(() -> listener.onTwilightStateChanged(state));
                }
            }
        }

        // Schedule an alarm to update the state at the next sunrise or sunset.
        if (state != null) {
            final boolean isNight = currentTimeMillis >= state.sunsetTimeMillis()
                    && currentTimeMillis < state.sunriseTimeMillis();
            long triggerAtMillis = isNight
                    ? state.sunriseTimeMillis() : state.sunsetTimeMillis();
            if (triggerAtMillis <= currentTimeMillis) {
                triggerAtMillis = currentTimeMillis + FALLBACK_ALARM_DELAY_MS;
            }
            mAlarmManager.setExact(AlarmManager.RTC, triggerAtMillis, TAG, this, mHandler);
        }
    }

    @Override
    public void onAlarm() {
        Slog.d(TAG, "onAlarm");
        updateTwilightState();
        if (mListening && isLocationStale(getBestKnownLocation())) {
            requestOneShotLocation(false /* force */);
        }
    }

    @Override
    public void onLocationChanged(@Nullable Location location) {
        if (location != null) {
            if (mLastLocation != null && isOlderLocation(location, mLastLocation)) {
                return;
            }
            Slog.d(TAG, "onLocationChanged:"
                    + " provider=" + location.getProvider()
                    + " accuracy=" + location.getAccuracy()
                    + " time=" + location.getTime());
            if (!isLocationStale(location)) {
                mAwaitingInitialFix = false;
                mHandler.removeMessages(MSG_RETRY_ONE_SHOT);
                cancelCurrentLocationRequest();
            }
            mLastLocation = location;
            updateTwilightState();
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
        if (mListening && (mAwaitingInitialFix || getBestKnownLocation() == null)) {
            requestOneShotLocation(false /* force */);
        }
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    /**
     * Calculates the twilight state for a specific location and time.
     *
     * @param location the location to use
     * @param timeMillis the reference time to use
     * @return the calculated {@link TwilightState}, or {@code null} if location is {@code null}
     */
    private static TwilightState calculateTwilightState(Location location, long timeMillis) {
        if (location == null) {
            return null;
        }

        final CalendarAstronomer ca = new CalendarAstronomer(
                location.getLongitude(), location.getLatitude());

        final Calendar noon = Calendar.getInstance();
        noon.setTimeInMillis(timeMillis);
        noon.set(Calendar.HOUR_OF_DAY, 12);
        noon.set(Calendar.MINUTE, 0);
        noon.set(Calendar.SECOND, 0);
        noon.set(Calendar.MILLISECOND, 0);
        ca.setTime(noon.getTimeInMillis());

        long sunriseTimeMillis = ca.getSunRiseSet(true /* rise */);
        long sunsetTimeMillis = ca.getSunRiseSet(false /* rise */);

        if (sunsetTimeMillis <= timeMillis) {
            noon.add(Calendar.DATE, 1);
            ca.setTime(noon.getTimeInMillis());
            sunriseTimeMillis = ca.getSunRiseSet(true /* rise */);
        } else if (sunriseTimeMillis > timeMillis) {
            noon.add(Calendar.DATE, -1);
            ca.setTime(noon.getTimeInMillis());
            sunsetTimeMillis = ca.getSunRiseSet(false /* rise */);
        }

        return new TwilightState(sunriseTimeMillis, sunsetTimeMillis);
    }
}
