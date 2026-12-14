package com.android.internal.gmscompat;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.ext.AppInfoExtFlag;
import android.ext.PackageId;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Installs sandboxed Google Play into a new managed profile if its admin app depends on Google
 * Play services, and makes the profile owner trust Play Store as an installer.
 *
 * <p>Sandboxed Google Play is a set of regular apps, which aren't installed into new profiles
 * automatically. Admin apps that are built with the Play services client library (Microsoft Intune
 * Company Portal, Android Device Policy, etc.) can't finish setting up the profile without it, and
 * they commonly restrict installs from unknown sources, which would block the apps that they ask
 * Play Store to install.
 *
 * <p>This runs in the process of the app that creates the profile (the work profile manager,
 * ManagedProvisioning), right after the profile is created and before the admin app is told that
 * provisioning is done, which means that it doesn't need any cooperation from either app. It only
 * uses the privileges that the work profile manager already has. Packages are only installed from
 * the current user, and only if they have a verified {@link PackageId} there, i.e. a valid Google
 * signature. No restricted permissions are allowlisted. A failure is logged and doesn't affect
 * provisioning: the profile is then set up as it would be without this class.
 *
 * <p>Like any install of an existing package by an app other than its update owner, this clears
 * the update owner of GmsCore and Play Store.
 */
public final class ManagedProfileGooglePlay {
    private static final String TAG = "ManagedProfileGooglePlay";

    private ManagedProfileGooglePlay() {}

    /**
     * Called after {@code profile} is created for the admin app {@code adminPackage}.
     */
    public static void onManagedProfileCreated(@NonNull PackageManager pm,
            @NonNull IPackageManager ipm, @NonNull DevicePolicyManager dpm,
            @NonNull String adminPackage, @NonNull UserHandle profile) {
        try {
            ApplicationInfo adminInfo = getApplicationInfo(pm, adminPackage);
            if (adminInfo == null
                    || !adminInfo.ext().hasFlag(AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY)) {
                return;
            }
            Log.i(TAG, adminPackage + " depends on Google Play services");

            // Check both packages before installing either of them. The certificate that Play
            // Store is trusted with is taken from the same lookup as its PackageId, which means
            // that a different package with the same name can't become trusted.
            if (!isGenuine(getApplicationInfo(pm, PackageId.GMS_CORE_NAME), PackageId.GMS_CORE)) {
                Log.w(TAG, PackageId.GMS_CORE_NAME + " is not installed, or is not genuine");
                return;
            }
            byte[] playStoreCert = getGenuinePlayStoreCertificateSha256(pm);
            if (playStoreCert == null) {
                Log.w(TAG, PackageId.PLAY_STORE_NAME + " is not installed, or is not genuine");
                return;
            }

            // GmsCore is installed first, Play Store depends on it
            if (install(ipm, PackageId.GMS_CORE_NAME, profile)
                    && install(ipm, PackageId.PLAY_STORE_NAME, profile)) {
                dpm.addTrustedInstallerPackage(profile, PackageId.PLAY_STORE_NAME, playStoreCert);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "unable to set up sandboxed Google Play in " + profile, e);
        }
    }

    private static boolean install(IPackageManager ipm, String packageName, UserHandle profile) {
        int res;
        try {
            // Unlike PackageManager#installExistingPackageAsUser(), this doesn't allowlist
            // restricted permissions
            res = ipm.installExistingPackageAsUser(packageName, profile.getIdentifier(),
                    /* installFlags= */ 0, PackageManager.INSTALL_REASON_POLICY,
                    /* whiteListedPermissions= */ null);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
        if (res != PackageManager.INSTALL_SUCCEEDED) {
            Log.e(TAG, "unable to install " + packageName + " in " + profile + ", result: " + res);
            return false;
        }
        Log.i(TAG, "installed " + packageName + " in " + profile);
        return true;
    }

    @Nullable
    private static ApplicationInfo getApplicationInfo(PackageManager pm, String packageName) {
        try {
            return pm.getApplicationInfo(packageName, /* flags= */ 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static boolean isGenuine(@Nullable ApplicationInfo ai, int expectedPackageId) {
        // PackageId is assigned by the OS only after the package signature is verified
        return ai != null && ai.ext().getPackageId() == expectedPackageId;
    }

    /**
     * Returns the SHA-256 digest of the signing certificate of Play Store if it is genuine, or
     * null.
     */
    @Nullable
    private static byte[] getGenuinePlayStoreCertificateSha256(PackageManager pm) {
        PackageInfo pi;
        try {
            pi = pm.getPackageInfo(PackageId.PLAY_STORE_NAME,
                    PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        if (!isGenuine(pi.applicationInfo, PackageId.PLAY_STORE)) {
            return null;
        }
        SigningInfo signingInfo = pi.signingInfo;
        Signature[] signers = signingInfo != null && !signingInfo.hasMultipleSigners()
                ? signingInfo.getApkContentsSigners() : null;
        if (signers == null || signers.length != 1) {
            Log.w(TAG, "unexpected signing info of " + PackageId.PLAY_STORE_NAME);
            return null;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
