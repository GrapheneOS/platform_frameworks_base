package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.util.Slog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Simple geofence: fires when the device enters or leaves a circle.
 * Params: "lat", "lng" (decimal degrees), "radius" (meters), "transition" 0 enter / 1 exit.
 * Uses network location updates (every 60 s / 50 m) only while a rule uses this trigger.
 */
public class AutomationLocationTriggerMonitor extends AutomationTriggerMonitor {
    private static final String TAG = "AutomationLocationTriggerMonitor";

    private LocationManager mLocationManager;
    private LocationListener mListener;
    private Listener mCallback;
    private List<AutomationTriggerSpec> mSpecs = new ArrayList<>();
    private final Map<String, Boolean> mInside = new HashMap<>();

    @Override public String getType() { return AutomationTypes.TRIGGER_LOCATION; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Enter/leave a place").setCategory("Location")
                .addString("lat", "Latitude")
                .addString("lng", "Longitude")
                .addInt("radius", "Radius (meters)")
                .addEnum("transition", "When", "Enter", "Exit")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mCallback = listener;
        mLocationManager = context.getSystemService(LocationManager.class);
        mListener = new LocationListener() {
            @Override public void onLocationChanged(Location loc) {
                check(loc);
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
        };
        try {
            mLocationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,
                    60_000L, 50f, mListener, handler.getLooper());
        } catch (RuntimeException e) {
            Slog.w(TAG, "Cannot request location updates", e);
        }
    }

    @Override
    public void onSpecsChanged(List<AutomationTriggerSpec> specs) {
        mSpecs = new ArrayList<>(specs);
        mInside.clear();
    }

    private static String key(AutomationTriggerSpec s) {
        return AutomationParams.getDouble(s.params, "lat", 0) + ","
                + AutomationParams.getDouble(s.params, "lng", 0) + ","
                + AutomationParams.getDouble(s.params, "radius", 100);
    }

    private void check(Location loc) {
        for (AutomationTriggerSpec s : mSpecs) {
            double lat = AutomationParams.getDouble(s.params, "lat", 0);
            double lng = AutomationParams.getDouble(s.params, "lng", 0);
            double radius = AutomationParams.getDouble(s.params, "radius", 100);
            Location center = new Location("automation");
            center.setLatitude(lat);
            center.setLongitude(lng);
            boolean inside = loc.distanceTo(center) <= radius;
            Boolean prev = mInside.put(key(s), inside);
            if (prev != null && prev != inside) {
                Bundle e = new Bundle();
                e.putDouble("lat", lat);
                e.putDouble("lng", lng);
                e.putDouble("radius", radius);
                e.putInt("transition", inside ? 0 : 1);
                mCallback.onTriggered(getType(), e);
            }
        }
    }

    @Override
    public void stop() {
        if (mLocationManager != null && mListener != null) {
            mLocationManager.removeUpdates(mListener);
        }
        mListener = null;
        mInside.clear();
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return AutomationParams.getDouble(spec.params, "lat", 0) == event.getDouble("lat")
                && AutomationParams.getDouble(spec.params, "lng", 0) == event.getDouble("lng")
                && AutomationParams.getDouble(spec.params, "radius", 100) == event.getDouble("radius")
                && AutomationParams.getInt(spec.params, "transition", 0) == event.getInt("transition");
    }
}
