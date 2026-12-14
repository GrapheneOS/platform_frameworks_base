package com.android.server.location;

import static com.android.server.location.LocationPermissions.PERMISSION_NONE;

import android.annotation.Nullable;
import android.content.Context;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.content.pm.PackageManagerInternal;
import android.ext.locscopes.LocationScope;
import android.location.Location;
import android.location.LocationManager;
import android.location.util.identity.CallerIdentity;
import android.os.Binder;
import android.os.SystemClock;
import android.os.UserHandle;

import com.android.server.LocalServices;

/**
 * GraphiumOS Location Scopes, system_server side. An app that has Location Scopes enabled, and
 * doesn't hold a location permission, gets the location that the user set for it instead of the
 * real one, or no location at all if none is set. GNSS listeners and geofences are ignored for it.
 *
 * See com.android.internal.app.LocationScopes for the app-side part.
 */
final class LocationScopesHooks {

    /**
     * Returns the caller's GosPackageState if Location Scopes applies to it, null otherwise.
     */
    @Nullable
    static GosPackageState getScopedState(CallerIdentity identity, int permissionLevel) {
        if (permissionLevel != PERMISSION_NONE) {
            return null;
        }
        return getScopedState(identity.getPackageName(), identity.getUid());
    }

    @Nullable
    private static GosPackageState getScopedState(String packageName, int uid) {
        if (packageName == null) {
            return null;
        }
        PackageManagerInternal pmi = LocalServices.getService(PackageManagerInternal.class);
        if (pmi == null) {
            return null;
        }
        int userId = UserHandle.getUserId(uid);
        final long token = Binder.clearCallingIdentity();
        try {
            // the package name comes from the caller, check that it belongs to it
            if (pmi.getPackageUid(packageName, 0, userId) != uid) {
                return null;
            }
            GosPackageState ps = pmi.getGosPackageState(packageName, userId);
            if (ps != null && ps.hasFlag(GosPackageStateFlag.LOCATION_SCOPES_ENABLED)) {
                return ps;
            }
            return null;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /**
     * Whether the calling app has Location Scopes enabled and no location permission. Used for
     * APIs that are ignored for such apps (GNSS listeners, geofences).
     */
    static boolean isScopedCaller(Context context, String packageName) {
        int uid = Binder.getCallingUid();
        int level = LocationPermissions.getPermissionLevel(context, uid, Binder.getCallingPid());
        return level == PERMISSION_NONE && getScopedState(packageName, uid) != null;
    }

    /** The location that the user set for the app, or null if none is set. */
    @Nullable
    static Location createLocation(GosPackageState ps, @Nullable String provider) {
        LocationScope scope = LocationScope.deserialize(ps);
        if (scope == null) {
            return null;
        }
        var l = new Location(provider != null ? provider : LocationManager.FUSED_PROVIDER);
        l.setLatitude(scope.latitude);
        l.setLongitude(scope.longitude);
        l.setAccuracy(scope.accuracyMeters);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        return l;
    }

    private LocationScopesHooks() {}
}
