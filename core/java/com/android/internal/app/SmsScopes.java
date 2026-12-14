package com.android.internal.app;

import android.Manifest;
import android.annotation.AnyThread;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.database.ContentObserver;
import android.ext.DerivedPackageFlag;
import android.ext.smsscopes.SmsScopesApi;
import android.net.Uri;


import com.android.internal.app.ContentProviderRedirector.ContentObserverList;

/**
 * App-side part of GraphiumOS SMS Scopes. When enabled, the app is told that it has the READ_SMS
 * permission if it declares it, and its SMS/MMS provider accesses are redirected to scoped
 * providers that return only the conversations that the user has allowed, and the messages that
 * the app wrote itself if the user allowed that.
 */
public class SmsScopes {
    private static volatile boolean isEnabled;
    private static int gosPsDerivedFlags;

    private static ContentObserverList contentObserverList;

    public static boolean isEnabled() {
        return isEnabled;
    }

    @AnyThread
    public static void maybeEnable(Context ctx, GosPackageState ps) {
        synchronized (SmsScopes.class) {
            if (isEnabled) {
                return;
            }

            if (ps != null && ps.hasFlag(GosPackageStateFlag.SMS_SCOPES_ENABLED)) {
                gosPsDerivedFlags = ps.derivedFlags;
                {
                    var col = new ContentObserverList();
                    String intentAction = SmsScopesApi.ACTION_NOTIFY_CONTENT_OBSERVERS;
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

        if (isSmsUri(uri)) {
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

        return isSmsUri(uri);
    }

    // the authorities of the SMS, MMS and combined message providers
    private static final String AUTH_SMS = "sms";
    private static final String AUTH_MMS = "mms";
    private static final String AUTH_MMS_SMS = "mms-sms";

    public static boolean isSmsUri(Uri uri) {
        String auth = uri.getAuthority();
        return AUTH_SMS.equals(auth) || AUTH_MMS.equals(auth) || AUTH_MMS_SMS.equals(auth);
    }

    public static String maybeTranslateAuthority(String auth) {
        if (!isEnabled || auth == null) {
            return null;
        }
        return switch (auth) {
            case AUTH_SMS -> SmsScopesApi.SCOPED_SMS_PROVIDER_AUTHORITY;
            case AUTH_MMS -> SmsScopesApi.SCOPED_MMS_PROVIDER_AUTHORITY;
            case AUTH_MMS_SMS -> SmsScopesApi.SCOPED_MMS_SMS_PROVIDER_AUTHORITY;
            default -> null;
        };
    }

    public static int getSpoofablePermissionDflag(String permName) {
        if (Manifest.permission.READ_SMS.equals(permName)) {
            return DerivedPackageFlag.HAS_READ_SMS_DECLARATION;
        }
        return 0;
    }

    private static int getSpoofableAppOpPermissionDflag(int op) {
        if (op == AppOpsManager.OP_READ_SMS) {
            return DerivedPackageFlag.HAS_READ_SMS_DECLARATION;
        }
        return 0;
    }
}
