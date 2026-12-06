package com.android.packageinstaller;

import android.annotation.Nullable;
import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;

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
 * <p>An installer that is trusted by the profile owner is treated like an installer that holds
 * INSTALL_PACKAGES, but only for confirmations of PackageInstaller sessions that it owns. Unlike
 * an INSTALL_PACKAGES holder, it isn't trusted when it starts an install of an APK from a URI,
 * with or without ACTION_VIEW or ACTION_INSTALL_PACKAGE. DISALLOW_INSTALL_APPS is still enforced,
 * and user confirmation is still required.
 */
public final class AdminTrustedInstaller {

    private AdminTrustedInstaller() {}

    /**
     * @param hasSessionId whether the install confirmation is for an existing PackageInstaller
     *                     session. The caller must check that the session is owned by the app that
     *                     launched the confirmation.
     * @param sourceInfo ApplicationInfo of the app that launched the install confirmation
     */
    public static boolean isTrustedSessionInstaller(@Nullable DevicePolicyManager dpm,
            boolean hasSessionId, @Nullable ApplicationInfo sourceInfo) {
        if (dpm == null || !hasSessionId || sourceInfo == null) {
            return false;
        }
        return dpm.isTrustedInstallerPackage(sourceInfo.packageName);
    }
}
