package com.android.server.pm;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.ArraySet;
import android.util.SparseArray;

/**
 * Apps the user hid ({@link Settings.Secure#HIDDEN_APPS}) are invisible to every app and to the
 * launcher: package queries and intent resolution filter them out, and their install, update and
 * uninstall broadcasts reach only system uids. Callers with an app id below
 * {@link Process#FIRST_APPLICATION_UID} (system_server, Settings, which runs as system) and the
 * hidden app itself still see it.
 */
public final class HiddenAppsPolicy {
    private static volatile SparseArray<ArraySet<String>> sHidden = new SparseArray<>();

    private HiddenAppsPolicy() {}

    /** Called, per user, for each package whose hidden state just changed. */
    interface ChangeListener {
        void onHiddenStateChanged(String packageName, int userId);
    }

    private static ChangeListener sListener;
    private static volatile ChangeListener sLauncherHideNotifier;

    /** LauncherAppsService registers here to be told when a package becomes hidden. */
    static void setLauncherHideNotifier(ChangeListener l) {
        sLauncherHideNotifier = l;
    }

    static void init(Context context, Handler handler, ChangeListener listener) {
        final Runnable reload = () -> reload(context);
        context.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.HIDDEN_APPS), false,
                new ContentObserver(handler) {
                    @Override public void onChange(boolean selfChange) { reload.run(); }
                }, UserHandle.USER_ALL);
        reload.run();            // initial load: nobody needs telling yet
        sListener = listener;
    }

    private static void reload(Context context) {
        final SparseArray<ArraySet<String>> next = new SparseArray<>();
        final android.os.UserManager um = context.getSystemService(android.os.UserManager.class);
        for (android.content.pm.UserInfo u : um.getAliveUsers()) {
            final String raw = Settings.Secure.getStringForUser(context.getContentResolver(),
                    Settings.Secure.HIDDEN_APPS, u.id);
            if (TextUtils.isEmpty(raw)) continue;
            final ArraySet<String> set = new ArraySet<>();
            for (String pkg : raw.split(";")) {
                if (!pkg.isEmpty()) set.add(pkg);
            }
            if (!set.isEmpty()) next.put(u.id, set);
        }
        final SparseArray<ArraySet<String>> prev = sHidden;
        sHidden = next;
        final ChangeListener l = sListener;
        if (l == null) return;
        // Tell launchers and other system listeners to re-read what they can see.
        final ArraySet<Integer> users = new ArraySet<>();
        for (int i = 0; i < next.size(); i++) users.add(next.keyAt(i));
        for (int i = 0; i < prev.size(); i++) users.add(prev.keyAt(i));
        for (int userId : users) {
            final ArraySet<String> now = next.get(userId, new ArraySet<>());
            final ArraySet<String> before = prev.get(userId, new ArraySet<>());
            for (String pkg : now) {
                if (before.contains(pkg)) continue;
                l.onHiddenStateChanged(pkg, userId);
                final ChangeListener launchers = sLauncherHideNotifier;
                if (launchers != null) launchers.onHiddenStateChanged(pkg, userId);
            }
            for (String pkg : before) {
                if (!now.contains(pkg)) l.onHiddenStateChanged(pkg, userId);
            }
        }
    }

    /** True if {@code pkg} is hidden for the user, ignoring who is asking. */
    public static boolean isHidden(String pkg, int userId) {
        final SparseArray<ArraySet<String>> all = sHidden;
        if (all.size() == 0) return false;
        final ArraySet<String> set = all.get(userId);
        return set != null && set.contains(pkg);
    }

    /** True if {@code pkg} is hidden for any user. */
    static boolean isHiddenForAnyUser(String pkg) {
        final SparseArray<ArraySet<String>> all = sHidden;
        for (int i = 0; i < all.size(); i++) {
            if (all.valueAt(i).contains(pkg)) return true;
        }
        return false;
    }

    /** True if the app should be invisible to the caller. The same-app case is handled by callers. */
    static boolean shouldFilter(String pkg, int callingUid, int userId) {
        if (UserHandle.getAppId(callingUid) < Process.FIRST_APPLICATION_UID) return false;
        return isHidden(pkg, userId);
    }
}
