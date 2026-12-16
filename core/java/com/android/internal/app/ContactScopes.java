package com.android.internal.app;

import android.Manifest;
import android.annotation.AnyThread;
import android.annotation.Nullable;
import android.app.AppOpsManager;
import android.content.ContentProvider;
import android.content.Context;
import android.content.IContentProvider;
import android.content.pm.ApplicationInfo;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.ContentObserver;
import android.ext.DerivedPackageFlag;
import android.ext.KnownSystemPackages;
import android.ext.cscopes.ContactScopesApi;
import android.net.Uri;
import android.os.UserHandle;
import android.provider.ContactsContract;
import android.provider.SimPhonebookContract;
import android.util.Log;

import com.android.internal.app.ContentProviderRedirector.ContentObserverList;

public class ContactScopes {
    private static final String TAG = "ContactScopes";

    private static volatile boolean isEnabled;
    private static int gosPsDerivedFlags;

    private static ContentObserverList contentObserverList;
    private static Context appContext;

    public static boolean isEnabled() {
        return isEnabled;
    }

    @AnyThread
    public static void maybeEnable(Context ctx, GosPackageState ps) {
        synchronized (ContactScopes.class) {
            if (isEnabled) {
                return;
            }

            if (ps != null && ps.hasFlag(GosPackageStateFlag.CONTACT_SCOPES_ENABLED)) {
                gosPsDerivedFlags = ps.derivedFlags;
                {
                    var col = new ContentObserverList();
                    String intentAction = ContactScopesApi.ACTION_NOTIFY_CONTENT_OBSERVERS;
                    // this broadcast is sent by PermissionController
                    String permission = Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
                    col.registerNotificationReceiver(ctx, intentAction, permission);
                    contentObserverList = col;
                }
                // ActivityThread supplies the app's base context before Application.attach().
                appContext = ctx;
                ContentProviderRedirector.enable();
                isEnabled = true;
            }
        }
    }

    public static void notifyContentObservers() {
        if (isEnabled) {
            contentObserverList.notifyObservers(ContactsContract.AUTHORITY);
        }
    }

    @Nullable
    private static IContentProvider clientProvider;

    /**
     * Queries are handled by this provider in the process of the app, against a copy of the
     * contacts data that the app is allowed to access, which is made by the scoped contacts
     * provider.
     */
    @Nullable
    public static IContentProvider maybeGetClientProvider(Context ctx, String auth) {
        if (!isEnabled) {
            return null;
        }

        if (!ContactsContract.AUTHORITY.equals(ContentProvider.getAuthorityWithoutUserId(auth))) {
            return null;
        }

        // the provider handles queries of the user of this process
        int userId = UserHandle.myUserId();
        if (ctx.getUserId() != userId
                || ContentProvider.getUserIdFromAuthority(auth, userId) != userId) {
            Log.w(TAG, "maybeGetClientProvider: userId mismatch");
            return null;
        }

        IContentProvider provider;
        synchronized (ContactScopes.class) {
            provider = clientProvider;
            if (provider == null) {
                try {
                    provider = loadClientProvider();
                } catch (PackageManager.NameNotFoundException | ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
                clientProvider = provider;
            }
        }
        return provider;
    }

    private static IContentProvider loadClientProvider()
            throws PackageManager.NameNotFoundException, ReflectiveOperationException {
        Context context = appContext;
        ApplicationInfo appInfo = context.getPackageManager()
                    .getApplicationInfo(KnownSystemPackages.get(context).contactsProvider,
                            PackageManager.MATCH_SYSTEM_ONLY);

        ClassLoader classLoader = context.createApplicationContext(appInfo,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY).getClassLoader();

        String clientProviderName = "com.android.providers.contacts.ClientScopedContactsProvider";

        Class clientProviderCls = Class.forName(clientProviderName, true, classLoader);
        var clientProvider = (ContentProvider) clientProviderCls.getConstructor().newInstance();

        var providerInfo = new ProviderInfo();
        providerInfo.authority = ContactsContract.AUTHORITY;
        providerInfo.name = clientProviderName;
        providerInfo.packageName = appInfo.packageName;
        providerInfo.applicationInfo = appInfo;
        clientProvider.attachInfo(context, providerInfo);

        return clientProvider.getIContentProvider();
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

        if (isContactsUri(uri)) {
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

        return isContactsUri(uri);
    }

    public static boolean isContactsUri(Uri uri) {
        return isContactsUriAuthority(uri.getAuthority());
    }

    public static boolean isContactsUriAuthority(String authority) {
        if (authority == null) {
            return false;
        }
        switch (authority) {
            case ContactsContract.AUTHORITY:
            case SimPhonebookContract.AUTHORITY:
            case ICC_PROVIDER_AUTHORITY:
                return true;
        }
        return false;
    }

    // legacy SIM phonebook provider
    public static final String ICC_PROVIDER_AUTHORITY = "icc";

    public static String maybeTranslateAuthority(String auth) {
        if (!isEnabled) {
            return null;
        }

        if (ContactsContract.AUTHORITY.equals(auth)) {
            return ContactScopesApi.SCOPED_CONTACTS_PROVIDER_AUTHORITY;
        }

        if (SimPhonebookContract.AUTHORITY.equals(auth)) {
            return SimPhonebookContract.AUTHORITY + ".stub";
        }

        if (ICC_PROVIDER_AUTHORITY.equals(auth)) {
            return ICC_PROVIDER_AUTHORITY + ".stub";
        }

        return null;
    }

    public static int getSpoofablePermissionDflag(String permName) {
        switch (permName) {
            case Manifest.permission.READ_CONTACTS:
                return DerivedPackageFlag.HAS_READ_CONTACTS_DECLARATION;
            case Manifest.permission.WRITE_CONTACTS:
                return DerivedPackageFlag.HAS_WRITE_CONTACTS_DECLARATION;
            case Manifest.permission.GET_ACCOUNTS:
                return DerivedPackageFlag.HAS_GET_ACCOUNTS_DECLARATION;
            default:
                return 0;
        }
    }

    private static int getSpoofableAppOpPermissionDflag(int op) {
        switch (op) {
            case AppOpsManager.OP_READ_CONTACTS:
                return DerivedPackageFlag.HAS_READ_CONTACTS_DECLARATION;
            case AppOpsManager.OP_WRITE_CONTACTS:
                return DerivedPackageFlag.HAS_WRITE_CONTACTS_DECLARATION;
            case AppOpsManager.OP_GET_ACCOUNTS:
                return DerivedPackageFlag.HAS_GET_ACCOUNTS_DECLARATION;
            default:
                return 0;
        }
    }
}
