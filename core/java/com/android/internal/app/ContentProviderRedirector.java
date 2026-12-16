package com.android.internal.app;

import android.annotation.Nullable;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.IContentProvider;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;
import android.util.Pair;

import java.util.ArrayList;
import java.util.Collections;

public class ContentProviderRedirector {

    private static volatile boolean isEnabled;

    public static void enable() {
        isEnabled = true;
    }

    /**
     * Returns a provider in this process that handles the given authority instead of the provider
     * of the authority, or null.
     */
    @Nullable
    public static IContentProvider getLocalContentProvider(Context context, String auth) {
        if (!isEnabled) {
            return null;
        }

        return ContactScopes.maybeGetClientProvider(context, auth);
    }

    public static String translateContentProviderAuthority(String auth) {
        if (!isEnabled) {
            return auth;
        }

        String t = null;

        if (t == null) {
            t = ContactScopes.maybeTranslateAuthority(auth);
        }
        if (t == null) {
            t = CallLogScopes.maybeTranslateAuthority(auth);
        }
        if (t == null) {
            t = CalendarScopes.maybeTranslateAuthority(auth);
        }
        if (t == null) {
            t = SmsScopes.maybeTranslateAuthority(auth);
        }
        if (t == null) {
            t = GservicesFlags.maybeTranslateAuthority(auth);
        }

        return t != null ? t : auth;
    }

    // registering a ContentObserver requires having the read permission for the underlying
    // ContentProvider
    public static boolean shouldSkipRegisterContentObserver(Uri uri, boolean notifyForDescendants,
                                                            ContentObserver observer, int userId) {
        if (!isEnabled) {
            return false;
        }

        if (ContactScopes.maybeInterceptRegisterContentObserver(uri, observer)) {
            return true;
        }
        if (CallLogScopes.maybeInterceptRegisterContentObserver(uri, observer)) {
            return true;
        }
        if (CalendarScopes.maybeInterceptRegisterContentObserver(uri, observer)) {
            return true;
        }
        if (SmsScopes.maybeInterceptRegisterContentObserver(uri, observer)) {
            return true;
        }

        return false;
    }

    public static boolean shouldSkipUnregisterContentObserver(ContentObserver observer) {
        if (!isEnabled) {
            return false;
        }

        if (ContactScopes.maybeInterceptUnregisterContentObserver(observer)) {
            return true;
        }
        if (CallLogScopes.maybeInterceptUnregisterContentObserver(observer)) {
            return true;
        }
        if (CalendarScopes.maybeInterceptUnregisterContentObserver(observer)) {
            return true;
        }
        if (SmsScopes.maybeInterceptUnregisterContentObserver(observer)) {
            return true;
        }

        return false;
    }

    public static boolean shouldSkipNotifyChange(Uri uri, @Nullable ContentObserver observer,
                                                 @ContentResolver.NotifyFlags int flags) {
        if (!isEnabled) {
            return false;
        }

        if (ContactScopes.shouldSkipNotifyChange(uri)) {
            return true;
        }
        if (CallLogScopes.shouldSkipNotifyChange(uri)) {
            return true;
        }
        if (CalendarScopes.shouldSkipNotifyChange(uri)) {
            return true;
        }
        if (SmsScopes.shouldSkipNotifyChange(uri)) {
            return true;
        }

        return false;
    }

    // a helper class for keeping track of skipped ContentObservers and for delivering content
    // change notifications to them manually (see shouldSkipRegisterContentObserver())
    public static class ContentObserverList {
        private final ArrayList<Pair<ContentObserver, ArrayList<Uri>>> list = new ArrayList<>();

        public void add(ContentObserver observer, Uri uri) {
            synchronized (list) {
                for (var pair : list) {
                    if (pair.first == observer) {
                        pair.second.add(uri);
                        return;
                    }
                }
                var uris = new ArrayList<Uri>();
                uris.add(uri);
                list.add(Pair.create(observer, uris));
            }
        }

        @Nullable
        public boolean remove(ContentObserver observer) {
            synchronized (list) {
                for (int i = 0, m = list.size(); i < m; ++i) {
                    var pair = list.get(i);
                    if (pair.first == observer) {
                        list.remove(i);
                        return true;
                    }
                }

                return false;
            }
        }

        public void notifyAllObservers() {
            notifyObservers(null);
        }

        public void notifyObservers(@Nullable String authority) {
            var pending = new ArrayList<Pair<ContentObserver, ArrayList<Uri>>>();
            synchronized (list) {
                for (var pair : list) {
                    // One observer can be registered for multiple authorities.
                    var matches = new ArrayList<Uri>();
                    for (Uri uri : pair.second) {
                        if (authority == null || authority.equals(uri.getAuthority())) {
                            matches.add(uri);
                        }
                    }
                    if (!matches.isEmpty()) {
                        pending.add(Pair.create(pair.first, matches));
                    }
                }
            }

            if (pending.isEmpty()) {
                return;
            }
            new Handler(Looper.getMainLooper()).post(() -> {
                int myUserId = UserHandle.myUserId();
                for (var pair : pending) {
                    var uris = Collections.unmodifiableList(pair.second);
                    pair.first.dispatchChange(false, uris, 0, myUserId);
                }
            });
        }

        class Receiver extends BroadcastReceiver {
            @Override
            public void onReceive(Context context, Intent intent) {
                Log.d("ContentChangeReceiver", intent.toString());
                notifyAllObservers();
            }
        }

        public void registerNotificationReceiver(Context ctx, String intentAction, String permission) {
            var receiver = new Receiver();
            var filter = new IntentFilter(intentAction);
            ctx.registerReceiver(receiver, filter, permission, null, Context.RECEIVER_EXPORTED);
        }
    }
}
