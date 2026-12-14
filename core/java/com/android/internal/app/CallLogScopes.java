package com.android.internal.app;

import android.Manifest;
import android.annotation.AnyThread;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.database.ContentObserver;
import android.ext.DerivedPackageFlag;
import android.ext.callscopes.CallLogScopesApi;
import android.net.Uri;
import android.provider.CallLog;

import com.android.internal.app.ContentProviderRedirector.ContentObserverList;

/**
 * App-side part of Call Log Scopes. When enabled, the app is told that it has the Call Log
 * permissions that it declares, and its call log provider accesses are redirected to
 * ScopedCallLogProvider, which returns only the calls that the user has allowed.
 */
public class CallLogScopes {
    private static volatile boolean isEnabled;
    private static int gosPsDerivedFlags;

    private static ContentObserverList contentObserverList;

    public static boolean isEnabled() {
        return isEnabled;
    }

    @AnyThread
    public static void maybeEnable(Context ctx, GosPackageState ps) {
        synchronized (CallLogScopes.class) {
            if (isEnabled) {
                return;
            }

            if (ps != null && ps.hasFlag(GosPackageStateFlag.CALL_LOG_SCOPES_ENABLED)) {
                gosPsDerivedFlags = ps.derivedFlags;
                {
                    var col = new ContentObserverList();
                    String intentAction = CallLogScopesApi.ACTION_NOTIFY_CONTENT_OBSERVERS;
                    // this broadcast is sent by PermissionController
                    String permission = Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
                    col.registerNotificationReceiver(ctx, intentAction, permission);
                    contentObserverList = col;
                }
                ContentProviderRedirector.enable();
                isEnabled = true;
            }
        }
    }

    // call only if isEnabled is true
    private static boolean shouldSpoofPermissionCheckInner(int permDflag) {
        if (permDflag == 0) {
            return false;
        }
        return (gosPsDerivedFlags & permDflag) != 0;
    }

    public static boolean shouldSpoofSelfPermissionCheck(String permName) {
        if (!isEnabled) {
            return false;
        }
        return shouldSpoofPermissionCheckInner(getSpoofablePermissionDflag(permName));
    }

    public static boolean shouldSpoofSelfAppOpCheck(int op) {
        if (!isEnabled) {
            return false;
        }
        return shouldSpoofPermissionCheckInner(getSpoofableAppOpPermissionDflag(op));
    }

    public static boolean maybeInterceptRegisterContentObserver(Uri uri, ContentObserver observer) {
        if (!isEnabled) {
            return false;
        }

        if (isCallLogUri(uri)) {
            contentObserverList.add(observer, uri);
            return true;
        }

        return false;
    }

    public static boolean maybeInterceptUnregisterContentObserver(ContentObserver observer) {
        if (!isEnabled) {
            return false;
        }

        return contentObserverList.remove(observer);
    }

    public static boolean shouldSkipNotifyChange(Uri uri) {
        if (!isEnabled) {
            return false;
        }

        return isCallLogUri(uri);
    }

    public static boolean isCallLogUri(Uri uri) {
        return isCallLogUriAuthority(uri.getAuthority());
    }

    public static boolean isCallLogUriAuthority(String authority) {
        if (authority == null) {
            return false;
        }
        switch (authority) {
            case CallLog.AUTHORITY:
            case CALL_COMPOSER_LOCATIONS_AUTHORITY:
                return true;
        }
        return false;
    }

    // see CallComposerLocationProvider in ContactsProvider, requires READ_CALL_LOG
    public static final String CALL_COMPOSER_LOCATIONS_AUTHORITY = "call_composer_locations";

    public static String maybeTranslateAuthority(String auth) {
        if (!isEnabled) {
            return null;
        }

        if (CallLog.AUTHORITY.equals(auth)) {
            return CallLogScopesApi.SCOPED_CALL_LOG_PROVIDER_AUTHORITY;
        }

        if (CALL_COMPOSER_LOCATIONS_AUTHORITY.equals(auth)) {
            return CALL_COMPOSER_LOCATIONS_AUTHORITY + ".stub";
        }

        return null;
    }

    public static int getSpoofablePermissionDflag(String permName) {
        switch (permName) {
            case Manifest.permission.READ_CALL_LOG:
                return DerivedPackageFlag.HAS_READ_CALL_LOG_DECLARATION;
            case Manifest.permission.WRITE_CALL_LOG:
                return DerivedPackageFlag.HAS_WRITE_CALL_LOG_DECLARATION;
            default:
                return 0;
        }
    }

    private static int getSpoofableAppOpPermissionDflag(int op) {
        switch (op) {
            case AppOpsManager.OP_READ_CALL_LOG:
                return DerivedPackageFlag.HAS_READ_CALL_LOG_DECLARATION;
            case AppOpsManager.OP_WRITE_CALL_LOG:
                return DerivedPackageFlag.HAS_WRITE_CALL_LOG_DECLARATION;
            default:
                return 0;
        }
    }
}
