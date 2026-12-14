package com.android.server.ext;

import android.annotation.Nullable;
import android.annotation.UserIdInt;
import android.app.AppBindArgs;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.content.pm.PackageManager;
import android.content.pm.PackageManagerInternal;
import android.content.pm.ProviderInfo;
import android.ext.PackageId;
import android.location.HookedLocationManager;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.ArraySet;
import android.util.Log;
import android.util.Slog;

import com.android.internal.app.CalendarScopes;
import com.android.internal.app.CallLogScopes;
import com.android.internal.app.ContactScopes;
import com.android.internal.app.GservicesFlags;
import com.android.internal.app.LocationScopes;
import com.android.internal.app.SmsScopes;
import com.android.server.pm.Computer;
import com.android.server.pm.GosPackageStatePmHooks;
import com.android.server.pm.ext.PackageExt;
import com.android.server.pm.ext.PackageHooks;
import com.android.server.pm.permission.SpecialRuntimePermUtils;
import com.android.server.pm.pkg.AndroidPackage;
import com.android.server.pm.pkg.PackageStateInternal;

import static java.util.Objects.requireNonNull;

public class PackageManagerHooks {
    private static final String TAG = "PackageManagerHooks";

    // Called when package enabled setting for a system package is deserialized from storage
    @Nullable
    public static Integer maybeOverrideSystemPackageEnabledSetting(String pkgName, @UserIdInt int userId) {
        switch (pkgName) {
            case PackageId.EUICC_SUPPORT_PIXEL_NAME:
                if (userId == UserHandle.USER_SYSTEM) {
                    // EuiccSupportPixel handles firmware updates of embedded secure element that is
                    // used for eSIM, NFC, Felica, etc and should always be enabled.
                    // It was previously unconditionally disabled after reboot.
                    return PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
                } else {
                    // one of the previous OS versions enabled EuiccSupportPixel in all users
                    return PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                }
            case PackageId.SYSTEM_KEYBOARD:
                return PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            default:
                return null;
        }
    }

    public static boolean shouldBlockGrantRuntimePermission(
            PackageManagerInternal pm, String permName, String packageName, int userId)
    {
        if (ContactScopes.getSpoofablePermissionDflag(permName) != 0) {
            GosPackageState gosPs = pm.getGosPackageState(packageName, userId);
            if (gosPs != null && gosPs.hasFlag(GosPackageStateFlag.CONTACT_SCOPES_ENABLED)) {
                String msg = "refusing to grant " + permName + " to " + packageName +
                        ": Contact Scopes is enabled";
                Slog.d("PermissionManager", msg);
                return true;
            }
        }

        if (CallLogScopes.getSpoofablePermissionDflag(permName) != 0) {
            GosPackageState gosPs = pm.getGosPackageState(packageName, userId);
            if (gosPs != null && gosPs.hasFlag(GosPackageStateFlag.CALL_LOG_SCOPES_ENABLED)) {
                String msg = "refusing to grant " + permName + " to " + packageName +
                        ": Call Log Scopes is enabled";
                Slog.d("PermissionManager", msg);
                return true;
            }
        }

        if (CalendarScopes.getSpoofablePermissionDflag(permName) != 0) {
            GosPackageState gosPs = pm.getGosPackageState(packageName, userId);
            if (gosPs != null && gosPs.hasFlag(GosPackageStateFlag.CALENDAR_SCOPES_ENABLED)) {
                String msg = "refusing to grant " + permName + " to " + packageName +
                        ": Calendar Scopes is enabled";
                Slog.d("PermissionManager", msg);
                return true;
            }
        }

        if (LocationScopes.getSpoofablePermissionDflag(permName) != 0) {
            GosPackageState gosPs = pm.getGosPackageState(packageName, userId);
            if (gosPs != null && gosPs.hasFlag(GosPackageStateFlag.LOCATION_SCOPES_ENABLED)) {
                String msg = "refusing to grant " + permName + " to " + packageName +
                        ": Location Scopes is enabled";
                Slog.d("PermissionManager", msg);
                return true;
            }
        }

        if (SmsScopes.getSpoofablePermissionDflag(permName) != 0) {
            GosPackageState gosPs = pm.getGosPackageState(packageName, userId);
            if (gosPs != null && gosPs.hasFlag(GosPackageStateFlag.SMS_SCOPES_ENABLED)) {
                String msg = "refusing to grant " + permName + " to " + packageName +
                        ": SMS Scopes is enabled";
                Slog.d("PermissionManager", msg);
                return true;
            }
        }

        return false;
    }

    @Nullable
    public static Bundle getExtraAppBindArgs(Context context, PackageManagerInternal pm,
                                             String packageName, int appUid, int pid) {
        if (android.os.Flags.isDevBuild()) {
            Slog.d("AppBindArgs", "obtaining args for pkgName " + packageName
                    + ", appUid " + appUid + ", pid " + pid);
        }

        // Note that:
        // - app UID differs from process UID for isolated processes
        // - for android:externalService processes (e.g. WebView processes), app UID and package
        // name values are client's, not host's

        final int appId = UserHandle.getAppId(appUid);
        final int userId = UserHandle.getUserId(appUid);

        Computer pmComputer = (Computer) pm.snapshot();

        PackageStateInternal pkgState = pmComputer.getPackageStateInternal(packageName);
        if (pkgState == null) {
            return null;
        }

        if (pkgState.getAppId() != appId) {
            return null;
        }

        AndroidPackage pkg = pkgState.getPkg();

        if (pkg == null) {
            return null;
        }

        // isSystem() remains true even if isUpdatedSystemApp() is true
        final boolean isUserApp = !pkgState.isSystem();

        GosPackageState unfilteredGosPs = pkgState.getUserStateOrDefault(userId).getGosPackageState();
        // GosPackageState that is filtered for the target app
        GosPackageState gosPs = GosPackageStatePmHooks.getFiltered(pmComputer, pkgState, unfilteredGosPs,
                appUid, pid, userId);

        ApplicationInfo appInfo =
                requireNonNull(pmComputer.getApplicationInfo(packageName, 0L, userId));

        int[] flagsArr = new int[AppBindArgs.FLAGS_ARRAY_LEN];
        flagsArr[AppBindArgs.FLAGS_IDX_SPECIAL_RUNTIME_PERMISSIONS] =
                SpecialRuntimePermUtils.getFlags(pkg, pkgState, userId);

        flagsArr[AppBindArgs.FLAGS_IDX_HOOKED_LOCATION_MANAGER] =
                HookedLocationManager.getFlags(gosPs, isUserApp);

        flagsArr[AppBindArgs.FLAGS_IDX_DYN_CODE_LOADING] =
                android.ext.dcl.DynCodeLoading.getAppBindFlags(context, userId, appInfo, unfilteredGosPs);
        flagsArr[AppBindArgs.FLAGS_IDX_GSERVICES_FLAGS_REDIRECT] =
                getGservicesFlagsRedirectFlag(pmComputer, appInfo, appUid, userId);

        var b = new Bundle();
        b.putParcelable(AppBindArgs.KEY_GOS_PACKAGE_STATE, gosPs);
        b.putIntArray(AppBindArgs.KEY_FLAGS_ARRAY, flagsArr);
        b.putStringArray(AppBindArgs.KEY_SYSTEM_IDMAP_PATHS, android.content.res.AssetManager.systemIdmapPaths_);

        return b;
    }

    private static int getGservicesFlagsRedirectFlag(
            Computer pmComputer, ApplicationInfo appInfo, int appUid, int userId) {
        if (appInfo.ext().getPackageId() != PackageId.EUICC_SUPPORT_PIXEL) {
            return 0;
        }

        // EuiccSupportPixel's package visibility policy prevents it from seeing GmsCore when
        // GmsCore is installed as a user app. If Gservices flags redirection is added for other
        // apps, handle their enablement policy separately instead of assuming the same visibility.
        ProviderInfo provider = pmComputer.resolveContentProvider(
                GservicesFlags.GSERVICES_AUTHORITY, 0L, userId, appUid);

        if (provider != null
                && provider.applicationInfo.ext().getPackageId() == PackageId.GMS_CORE) {
            Slog.w(TAG, "not enabling Gservices flags redirect for " + appInfo.packageName
                    + ": can query "
                    + PackageId.GMS_CORE_NAME);
            return 0;
        }

        if (Log.isLoggable(TAG, Log.VERBOSE)) {
            Slog.v(TAG, "enabling Gservices flags redirect for " + appInfo.packageName);
        }

        return 1;
    }

    // Called when AppsFilter decides whether to restrict package visibility
    public static boolean shouldFilterApplication(
            @Nullable PackageStateInternal callingPkgSetting,
            ArraySet<PackageStateInternal> callingSharedPkgSettings,
            int callingUserId,
            PackageStateInternal targetPkgSetting, int targetUserId
    ) {
        if (callingPkgSetting != null && restrictedVisibilityPackages.contains(callingPkgSetting.getPackageName())) {
            if (!targetPkgSetting.isSystem()) {
                return true;
            }
        }

        if (restrictedVisibilityPackages.contains(targetPkgSetting.getPackageName())) {
            if (callingPkgSetting != null) {
                return !callingPkgSetting.isSystem();
            } else {
                for (int i = callingSharedPkgSettings.size() - 1; i >= 0; i--) {
                    if (!callingSharedPkgSettings.valueAt(i).isSystem()) {
                        return true;
                    }
                }
            }
        }

        if (PackageHooks.shouldBlockAppsFilterVisibility(
                callingPkgSetting, callingSharedPkgSettings, callingUserId,
                targetPkgSetting, targetUserId)
        ) {
            return true;
        }

        if (callingPkgSetting != null && isPlayStoreFrontend(callingPkgSetting.getPackageName())) {
            AndroidPackage pkg = targetPkgSetting.getPkg();
            if (pkg != null) {
                switch (PackageExt.get(pkg).getPackageId()) {
                    case PackageId.GMS_CORE:
                    case PackageId.PLAY_STORE:
                    case PackageId.EUICC_SUPPORT_PIXEL:
                    case PackageId.G_EUICC_LPA:
                    case PackageId.PIXEL_CAMERA_SERVICES:
                    case PackageId.ANDROID_AUTO:
                    case PackageId.PIXEL_HEALTH:
                        return true;
                }
            }
        }

        return false;
    }

    private static boolean isPlayStoreFrontend(String pkg) {
        switch (pkg) {
            case "com.aurora.store":
            case "com.aurora.store.nightly":
                return true;
        }
        return false;
    }

    // Packages in this array are restricted from interacting with and being interacted by non-system apps
    private static final ArraySet<String> restrictedVisibilityPackages = new ArraySet<>(new String[] {
    });
}
