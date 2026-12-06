package com.android.packageinstaller;

import android.annotation.Nullable;
import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;
import android.os.Process;

/**
 * Installers that the profile owner of the current user trusts, see
 * {@link DevicePolicyManager#isTrustedInstallerPackage(String)}.
 *
 * <p>Managed profiles have DISALLOW_INSTALL_UNKNOWN_SOURCES set by default, and admins commonly
 * prevent the user from allowing apps to install other apps. On other OSes, apps are distributed
 * to managed profiles by Play Store, which is a privileged app that holds INSTALL_PACKAGES there,
 * i.e. a trusted source. Sandboxed Play Store is a regular app, which means that each install
 * that it attempts in a managed profile is blocked, including installs of apps that are mandated
 * by the admin.
 *
 * <p>An installer that is trusted by the profile owner is treated the same as an installer that
 * holds INSTALL_PACKAGES: only installs via PackageInstaller sessions that it creates itself are
 * trusted. DISALLOW_INSTALL_APPS is still enforced, and user confirmation is still required.
 */
public final class AdminTrustedInstaller {

    private AdminTrustedInstaller() {}

    /**
     * @param isIntentInstall whether the install was started via ACTION_VIEW or
     *                        ACTION_INSTALL_PACKAGE rather than via a PackageInstaller session
     * @param sourceInfo ApplicationInfo of the package that launched the install confirmation
     * @param originatingUid uid that is considered to be the origin of the install
     */
    public static boolean isTrustedSessionInstaller(@Nullable DevicePolicyManager dpm,
            boolean isIntentInstall, @Nullable ApplicationInfo sourceInfo, int originatingUid) {
        if (dpm == null || isIntentInstall || sourceInfo == null
                || originatingUid == Process.INVALID_UID) {
            return false;
        }
        // Don't trust installs that are proxied on behalf of another app
        if (sourceInfo.uid != originatingUid) {
            return false;
        }
        return dpm.isTrustedInstallerPackage(sourceInfo.packageName);
    }
}
