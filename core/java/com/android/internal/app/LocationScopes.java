package com.android.internal.app;

import android.Manifest;
import android.annotation.AnyThread;
import android.app.AppOpsManager;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.ext.DerivedPackageFlag;

/**
 * App-side part of GraphiumOS Location Scopes. When enabled, the app is told that it has the
 * location permissions that it declares. LocationManagerService gives it the location that the
 * user set in the Location Scopes UI instead of the real one.
 */
public class LocationScopes {
    private static volatile boolean isEnabled;
    private static int gosPsDerivedFlags;

    @AnyThread
    public static void maybeEnable(GosPackageState ps) {
        synchronized (LocationScopes.class) {
            if (isEnabled) {
                return;
            }
            if (ps != null && ps.hasFlag(GosPackageStateFlag.LOCATION_SCOPES_ENABLED)) {
                gosPsDerivedFlags = ps.derivedFlags;
                isEnabled = true;
            }
        }
    }

    private static boolean shouldSpoof(int permDflag) {
        return permDflag != 0 && (gosPsDerivedFlags & permDflag) != 0;
    }

    public static boolean shouldSpoofSelfPermissionCheck(String permName) {
        return isEnabled && shouldSpoof(getSpoofablePermissionDflag(permName));
    }

    public static boolean shouldSpoofSelfAppOpCheck(int op) {
        if (!isEnabled) {
            return false;
        }
        int dflag = switch (op) {
            case AppOpsManager.OP_FINE_LOCATION ->
                    DerivedPackageFlag.HAS_ACCESS_FINE_LOCATION_DECLARATION;
            case AppOpsManager.OP_COARSE_LOCATION ->
                    DerivedPackageFlag.HAS_ACCESS_COARSE_LOCATION_DECLARATION;
            default -> 0;
        };
        return shouldSpoof(dflag);
    }

    public static int getSpoofablePermissionDflag(String permName) {
        return switch (permName) {
            case Manifest.permission.ACCESS_FINE_LOCATION ->
                    DerivedPackageFlag.HAS_ACCESS_FINE_LOCATION_DECLARATION;
            case Manifest.permission.ACCESS_COARSE_LOCATION ->
                    DerivedPackageFlag.HAS_ACCESS_COARSE_LOCATION_DECLARATION;
            default -> 0;
        };
    }
}
