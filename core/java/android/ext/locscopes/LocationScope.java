package android.ext.locscopes;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.GosPackageState;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * GraphiumOS Location Scopes: the location that an app with Location Scopes enabled gets instead
 * of the real one. Stored in {@link GosPackageState#locationScopes}.
 */
@SystemApi
public final class LocationScope {
    private static final String TAG = "LocationScope";
    private static final int VERSION = 0;

    public final double latitude;
    public final double longitude;
    /** Horizontal accuracy in meters reported with the location. */
    public final float accuracyMeters;

    public LocationScope(double latitude, double longitude, float accuracyMeters) {
        if (!isValid(latitude, longitude, accuracyMeters)) {
            throw new IllegalArgumentException();
        }
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyMeters = accuracyMeters;
    }

    public static boolean isValid(double latitude, double longitude, float accuracyMeters) {
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
                && accuracyMeters > 0 && accuracyMeters <= 100_000;
    }

    @NonNull
    public byte[] serialize() {
        var bos = new ByteArrayOutputStream(24);
        var s = new DataOutputStream(bos);
        try {
            s.writeByte(VERSION);
            s.writeDouble(latitude);
            s.writeDouble(longitude);
            s.writeFloat(accuracyMeters);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bos.toByteArray();
    }

    /** Returns the location that is set for the package, or null if none is set. */
    @Nullable
    public static LocationScope deserialize(@NonNull GosPackageState gosPackageState) {
        byte[] ser = gosPackageState.locationScopes;
        if (ser == null) {
            return null;
        }
        var s = new DataInputStream(new ByteArrayInputStream(ser));
        try {
            int version = s.readByte();
            if (version != VERSION) {
                Log.e(TAG, "unexpected version " + version);
                return null;
            }
            double lat = s.readDouble();
            double lon = s.readDouble();
            float acc = s.readFloat();
            if (!isValid(lat, lon, acc)) {
                Log.e(TAG, "invalid location");
                return null;
            }
            return new LocationScope(lat, lon, acc);
        } catch (IOException e) {
            Log.e(TAG, "", e);
            return null;
        }
    }

    @NonNull
    public static Intent createConfigActivityIntent(@NonNull String targetPkg) {
        var i = new Intent();
        String pkg = "com.android.permissioncontroller";
        i.setComponent(ComponentName.createRelative(pkg, ".locscopes.LocationScopesActivity"));
        i.putExtra(Intent.EXTRA_PACKAGE_NAME, targetPkg);
        return i;
    }
}
