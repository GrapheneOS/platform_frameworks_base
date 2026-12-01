package com.android.server.twilight;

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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.AlarmManager;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.os.UserHandle;
import android.test.AndroidTestCase;

import org.mockito.ArgumentCaptor;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class TwilightServiceTest extends AndroidTestCase {

    private TwilightService mTwilightService;
    private Location mInitialLocation;

    @Override
    protected void setUp() throws Exception {
        final Context context = getContext();
        mTwilightService = new TwilightService(context);
        mTwilightService.mAlarmManager =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        mInitialLocation = createMockLocation(10.0, 10.0);
        mTwilightService.onLocationChanged(mInitialLocation);
    }

    @Override
    protected void tearDown() throws Exception {
        mTwilightService = null;
        mInitialLocation = null;
    }

    public void testValidLocation_updatedLocation() {
        final TwilightState priorState = mTwilightService.mLastTwilightState;
        final Location validLocation = createMockLocation(35.0, 35.0);
        mTwilightService.onLocationChanged(validLocation);
        assertEquals(mTwilightService.mLastLocation, validLocation);
        assertNotSame(priorState, mTwilightService.mLastTwilightState);
    }

    public void testInvalidLocation_ignoreLocationUpdate() {
        final TwilightState priorState = mTwilightService.mLastTwilightState;
        final Location invalidLocation = createMockLocation(0.0, 0.0);
        mTwilightService.onLocationChanged(invalidLocation);
        assertEquals(mTwilightService.mLastLocation, mInitialLocation);
        assertEquals(priorState, mTwilightService.mLastTwilightState);
    }

    public void testStartListening_usesNetworkAndPassiveWithoutFused() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.hasProvider(LocationManager.NETWORK_PROVIDER)).thenReturn(true);
        when(locationManager.getLastLocation()).thenReturn(mInitialLocation);
        mTwilightService.mLocationManager = locationManager;

        mTwilightService.startListening();
        try {
            final ArgumentCaptor<LocationRequest> networkCaptor =
                    ArgumentCaptor.forClass(LocationRequest.class);
            verify(locationManager).requestLocationUpdates(
                    eq(LocationManager.NETWORK_PROVIDER),
                    networkCaptor.capture(),
                    any(),
                    eq(mTwilightService));
            verify(locationManager, never()).requestLocationUpdates(
                    eq(LocationManager.FUSED_PROVIDER), any(), any(), any(LocationListener.class));
            final LocationRequest networkRequest = networkCaptor.getValue();
            assertEquals(LocationRequest.QUALITY_LOW_POWER, networkRequest.getQuality());
            assertEquals(TimeUnit.HOURS.toMillis(1), networkRequest.getIntervalMillis());
            assertEquals(TimeUnit.MINUTES.toMillis(10),
                    networkRequest.getMinUpdateIntervalMillis());

            final ArgumentCaptor<LocationRequest> passiveCaptor =
                    ArgumentCaptor.forClass(LocationRequest.class);
            final ArgumentCaptor<LocationListener> passiveListenerCaptor =
                    ArgumentCaptor.forClass(LocationListener.class);
            verify(locationManager).requestLocationUpdates(
                    eq(LocationManager.PASSIVE_PROVIDER),
                    passiveCaptor.capture(),
                    any(),
                    passiveListenerCaptor.capture());
            assertEquals(LocationRequest.PASSIVE_INTERVAL,
                    passiveCaptor.getValue().getIntervalMillis());
            assertEquals(TimeUnit.MINUTES.toMillis(10),
                    passiveCaptor.getValue().getMinUpdateIntervalMillis());
            assertNotSame(mTwilightService, passiveListenerCaptor.getValue());
        } finally {
            mTwilightService.stopListening();
        }
        verify(locationManager, times(2)).removeUpdates(any(LocationListener.class));
    }

    @SuppressWarnings("unchecked")
    public void testStartListening_fallsBackToOneShotGpsWhenNetworkTimesOut() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.getLastLocation()).thenReturn(null);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;
        mTwilightService.mLastLocation = null;

        mTwilightService.startListening();
        try {
            final ArgumentCaptor<CancellationSignal> signalCaptor =
                    ArgumentCaptor.forClass(CancellationSignal.class);
            final ArgumentCaptor<Consumer<Location>> networkCallbackCaptor =
                    ArgumentCaptor.forClass(Consumer.class);
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.NETWORK_PROVIDER),
                    signalCaptor.capture(),
                    any(),
                    networkCallbackCaptor.capture());

            // Network one-shot times out with null -> should fall back to bounded one-shot GPS.
            networkCallbackCaptor.getValue().accept(null);

            final ArgumentCaptor<Consumer<Location>> gpsCallbackCaptor =
                    ArgumentCaptor.forClass(Consumer.class);
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER),
                    eq(signalCaptor.getValue()),
                    any(),
                    gpsCallbackCaptor.capture());

            final Location gpsFix = createMockLocation(37.7, -122.4);
            gpsCallbackCaptor.getValue().accept(gpsFix);
            assertEquals(gpsFix, mTwilightService.mLastLocation);
        } finally {
            mTwilightService.stopListening();
        }
    }

    public void testStartListening_cancelsOneShotOnStopListening() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.getLastLocation()).thenReturn(null);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(false);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;
        mTwilightService.mLastLocation = null;

        mTwilightService.startListening();
        final ArgumentCaptor<CancellationSignal> signalCaptor =
                ArgumentCaptor.forClass(CancellationSignal.class);
        verify(locationManager).getCurrentLocation(
                eq(LocationManager.GPS_PROVIDER),
                signalCaptor.capture(),
                any(),
                any());
        assertFalse(signalCaptor.getValue().isCanceled());

        mTwilightService.stopListening();
        assertTrue(signalCaptor.getValue().isCanceled());
    }

    @SuppressWarnings("unchecked")
    public void testOnAlarm_refreshesStaleLocationWhenNetworkDisabled() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(false);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;

        final Location freshLocation = createMockLocation(40.0, -74.0);
        freshLocation.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        mTwilightService.mLastLocation = freshLocation;
        when(locationManager.getLastLocation()).thenReturn(freshLocation);

        mTwilightService.startListening();
        try {
            mTwilightService.onAlarm();
            verify(locationManager, never()).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER), any(CancellationSignal.class), any(), any());

            final Location staleLocation = createMockLocation(40.0, -74.0);
            staleLocation.setTime(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(13));
            mTwilightService.mLastLocation = staleLocation;

            final ArgumentCaptor<Consumer<Location>> gpsCallbackCaptor =
                    ArgumentCaptor.forClass(Consumer.class);
            mTwilightService.onAlarm();
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER), any(CancellationSignal.class), any(),
                    gpsCallbackCaptor.capture());
            // Complete the first request so the second alarm exercises the 15-minute cooldown.
            gpsCallbackCaptor.getValue().accept(null);

            // A second alarm immediately afterwards must be rate-limited.
            mTwilightService.onAlarm();
            verify(locationManager, times(1)).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER), any(CancellationSignal.class), any(), any());
        } finally {
            mTwilightService.stopListening();
        }
    }

    @SuppressWarnings("unchecked")
    public void testStartListening_schedulesRetryWhenInitialGpsTimesOut() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.getLastLocation()).thenReturn(null);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(false);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;
        mTwilightService.mLastLocation = null;

        mTwilightService.startListening();
        try {
            final ArgumentCaptor<Consumer<Location>> gpsCallbackCaptor =
                    ArgumentCaptor.forClass(Consumer.class);
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER),
                    any(CancellationSignal.class),
                    any(),
                    gpsCallbackCaptor.capture());

            gpsCallbackCaptor.getValue().accept(null);
            assertTrue(mTwilightService.hasPendingOneShotRetry());
        } finally {
            mTwilightService.stopListening();
        }
        assertFalse(mTwilightService.hasPendingOneShotRetry());
    }

    public void testOnLocationChanged_ignoresOlderFixAndKeepsOneShotOnStaleFix() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.getLastLocation()).thenReturn(null);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(false);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;
        mTwilightService.mLastLocation = null;

        mTwilightService.startListening();
        try {
            final ArgumentCaptor<CancellationSignal> signalCaptor =
                    ArgumentCaptor.forClass(CancellationSignal.class);
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER),
                    signalCaptor.capture(),
                    any(),
                    any());

            final long freshNanos = Math.max(
                    SystemClock.elapsedRealtimeNanos(), TimeUnit.MINUTES.toNanos(10));
            final Location stalePassive = createMockLocation(40.0, -74.0);
            stalePassive.setTime(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(13));
            mTwilightService.onLocationChanged(stalePassive);
            assertEquals(stalePassive, mTwilightService.mLastLocation);
            // A stale passive fix must not cancel the active one-shot acquisition.
            assertFalse(signalCaptor.getValue().isCanceled());

            final Location freshFix = createMockLocation(37.7, -122.4);
            freshFix.setElapsedRealtimeNanos(freshNanos);
            mTwilightService.onLocationChanged(freshFix);
            assertEquals(freshFix, mTwilightService.mLastLocation);
            assertTrue(signalCaptor.getValue().isCanceled());

            final Location olderFix = createMockLocation(10.0, 10.0);
            olderFix.setElapsedRealtimeNanos(freshNanos - TimeUnit.MINUTES.toNanos(5));
            mTwilightService.onLocationChanged(olderFix);
            assertEquals(freshFix, mTwilightService.mLastLocation);
        } finally {
            mTwilightService.stopListening();
        }
    }

    @SuppressWarnings("unchecked")
    public void testInitialRetryRetainedAfterStalePassiveFix() {
        final LocationManager locationManager = mock(LocationManager.class);
        when(locationManager.getLastLocation()).thenReturn(null);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.NETWORK_PROVIDER, UserHandle.CURRENT)).thenReturn(false);
        when(locationManager.isProviderEnabledForUser(
                LocationManager.GPS_PROVIDER, UserHandle.CURRENT)).thenReturn(true);
        mTwilightService.mLocationManager = locationManager;
        mTwilightService.mLastLocation = null;

        mTwilightService.startListening();
        try {
            final ArgumentCaptor<Consumer<Location>> gpsCallbackCaptor =
                    ArgumentCaptor.forClass(Consumer.class);
            verify(locationManager).getCurrentLocation(
                    eq(LocationManager.GPS_PROVIDER),
                    any(CancellationSignal.class),
                    any(),
                    gpsCallbackCaptor.capture());

            final Location stalePassive = createMockLocation(40.0, -74.0);
            stalePassive.setTime(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(13));
            mTwilightService.onLocationChanged(stalePassive);

            gpsCallbackCaptor.getValue().accept(null);
            assertTrue(mTwilightService.hasPendingOneShotRetry());
        } finally {
            mTwilightService.stopListening();
        }
    }

    private Location createMockLocation(double latitude, double longitude) {
        // There's no empty constructor, so we initialize with a string and quickly reset it.
        final Location location = new Location("");
        location.reset();
        location.setLatitude(latitude);
        location.setLongitude(longitude);
        return location;
    }

}
