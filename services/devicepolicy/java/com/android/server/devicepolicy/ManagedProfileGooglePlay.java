package com.android.server.devicepolicy;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.UserIdInt;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.ext.AppInfoExtFlag;
import android.ext.PackageId;

import com.android.server.utils.Slogf;

/**
 * Installs sandboxed Google Play into a managed profile that is being created for an admin (DPC)
 * app that depends on Google Play services.
 *
 * <p>Sandboxed Google Play is a set of regular apps, which are not installed into new users and
 * profiles automatically. DPC apps that are built with the Play services client library (Android
 * Device Policy, Microsoft Intune Company Portal, etc.) fail to set up the work profile without it.
 *
 * <p>This runs during profile creation, after the profile owner is set and before the profile is
 * started, which means that the DPC never observes the profile without Google Play. It follows
 * the existing upstream installation of the device policy management role holder into the new
 * profile. Packages are only ever installed from the parent user, and only if they are already
 * installed there and have a verified {@link PackageId}, i.e. a valid Google signature. No
 * restricted permissions are allowlisted.
 */
final class ManagedProfileGooglePlay {
    private static final String TAG = "ManagedProfileGooglePlay";

    /** GmsCore is installed first, Play Store depends on it. GSF is no longer needed. */
    static final String[] PACKAGE_NAMES = {
            PackageId.GMS_CORE_NAME,
            PackageId.PLAY_STORE_NAME,
    };

    private static final int[] PACKAGE_IDS = {
            PackageId.GMS_CORE,
            PackageId.PLAY_STORE,
    };

    interface Packages {
        /** Returns null if the package is not installed in the given user. */
        @Nullable
        ApplicationInfo getApplicationInfo(@NonNull String packageName, @UserIdInt int userId);

        /** Returns a PackageManager.INSTALL_* status code. */
        int installExistingPackage(@NonNull String packageName, @UserIdInt int userId);
    }

    private ManagedProfileGooglePlay() {}

    /**
     * Installs GmsCore and Play Store from {@code parentUserId} into {@code profileUserId} if
     * {@code adminPackage} depends on Google Play services.
     *
     * @return true if genuine Play Store is installed in the profile afterwards because of this
     * call, i.e. if the profile owner should trust Play Store as an installer.
     */
    static boolean maybeInstall(@NonNull Packages packages, @NonNull String adminPackage,
            @UserIdInt int parentUserId, @UserIdInt int profileUserId) {
        ApplicationInfo adminInfo = packages.getApplicationInfo(adminPackage, parentUserId);
        if (adminInfo == null
                || !adminInfo.ext().hasFlag(AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY)) {
            return false;
        }
        Slogf.i(TAG, "%s depends on Google Play services", adminPackage);

        // Check every package before installing any of them, to avoid a partial install
        for (int i = 0; i < PACKAGE_NAMES.length; ++i) {
            String pkgName = PACKAGE_NAMES[i];
            if (!isGenuine(packages.getApplicationInfo(pkgName, parentUserId), PACKAGE_IDS[i])) {
                Slogf.w(TAG, "%s is not installed in user %d, or is not genuine",
                        pkgName, parentUserId);
                return false;
            }
        }

        for (int i = 0; i < PACKAGE_NAMES.length; ++i) {
            String pkgName = PACKAGE_NAMES[i];
            ApplicationInfo existing = packages.getApplicationInfo(pkgName, profileUserId);
            if (existing != null) {
                if (!isGenuine(existing, PACKAGE_IDS[i])) {
                    Slogf.w(TAG, "%s in user %d is not genuine", pkgName, profileUserId);
                    return false;
                }
                continue;
            }
            int res = packages.installExistingPackage(pkgName, profileUserId);
            if (res != PackageManager.INSTALL_SUCCEEDED) {
                Slogf.e(TAG, "unable to install %s in user %d, result: %d",
                        pkgName, profileUserId, res);
                return false;
            }
            Slogf.i(TAG, "installed %s in user %d", pkgName, profileUserId);
        }
        return true;
    }

    private static boolean isGenuine(@Nullable ApplicationInfo ai, int expectedPackageId) {
        // PackageId is assigned by the OS only after the package signature is verified
        return ai != null && ai.ext().getPackageId() == expectedPackageId;
    }
}
