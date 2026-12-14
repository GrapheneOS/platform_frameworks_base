package com.android.internal.app;

import android.Manifest;
import android.annotation.AnyThread;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.database.ContentObserver;
import android.ext.DerivedPackageFlag;
import android.ext.calscopes.CalendarScopesApi;
import android.net.Uri;
import android.provider.CalendarContract;

import com.android.internal.app.ContentProviderRedirector.ContentObserverList;

/**
 * App-side part of Calendar Scopes. When enabled, the app is told that it has the Calendar
 * permissions that it declares, and its calendar provider accesses are redirected to
 * ScopedCalendarProvider, which returns only the calendars and events that the user has allowed.
 */
public class CalendarScopes {
    private static volatile boolean isEnabled;
    private static int gosPsDerivedFlags;

    private static ContentObserverList contentObserverList;

    public static boolean isEnabled() {
        return isEnabled;
    }

    @AnyThread
    public static void maybeEnable(Context ctx, GosPackageState ps) {
        synchronized (CalendarScopes.class) {
            if (isEnabled) {
                return;
            }

            if (ps != null && ps.hasFlag(GosPackageStateFlag.CALENDAR_SCOPES_ENABLED)) {
                gosPsDerivedFlags = ps.derivedFlags;
                {
                    var col = new ContentObserverList();
                    String intentAction = CalendarScopesApi.ACTION_NOTIFY_CONTENT_OBSERVERS;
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

        if (isCalendarUri(uri)) {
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

        return isCalendarUri(uri);
    }

    public static boolean isCalendarUri(Uri uri) {
        return CalendarContract.AUTHORITY.equals(uri.getAuthority());
    }

    public static String maybeTranslateAuthority(String auth) {
        if (!isEnabled) {
            return null;
        }

        if (CalendarContract.AUTHORITY.equals(auth)) {
            return CalendarScopesApi.SCOPED_CALENDAR_PROVIDER_AUTHORITY;
        }

        return null;
    }

    public static int getSpoofablePermissionDflag(String permName) {
        switch (permName) {
            case Manifest.permission.READ_CALENDAR:
                return DerivedPackageFlag.HAS_READ_CALENDAR_DECLARATION;
            case Manifest.permission.WRITE_CALENDAR:
                return DerivedPackageFlag.HAS_WRITE_CALENDAR_DECLARATION;
            default:
                return 0;
        }
    }

    private static int getSpoofableAppOpPermissionDflag(int op) {
        switch (op) {
            case AppOpsManager.OP_READ_CALENDAR:
                return DerivedPackageFlag.HAS_READ_CALENDAR_DECLARATION;
            case AppOpsManager.OP_WRITE_CALENDAR:
                return DerivedPackageFlag.HAS_WRITE_CALENDAR_DECLARATION;
            default:
                return 0;
        }
    }
}
