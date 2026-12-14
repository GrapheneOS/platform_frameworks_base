package com.android.server.automation.trigger;

import android.app.Notification;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import com.android.server.LocalServices;
import com.android.server.notification.NotificationManagerInternal;

import java.util.function.Consumer;

/**
 * Fires when any app posts a notification.
 * Params: "package" optional app (empty = any app); "title" optional text the title must
 * contain; "content" optional text the notification body must contain.
 */
public class AutomationNotificationTriggerMonitor extends AutomationTriggerMonitor {
    private NotificationManagerInternal mNm;
    private Consumer<StatusBarNotification> mListener;

    @Override public String getType() { return AutomationTypes.TRIGGER_NOTIFICATION; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Notification received").setCategory("Apps")
                .addString("package", "From app (empty = any app)")
                .addString("title", "Title contains (optional)")
                .addString("content", "Content contains (optional)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mNm = LocalServices.getService(NotificationManagerInternal.class);
        if (mNm == null) return;
        mListener = sbn -> {
            Notification n = sbn.getNotification();
            // Ongoing/foreground-service and group-summary notifications are not "new" messages.
            if ((n.flags & (Notification.FLAG_FOREGROUND_SERVICE
                    | Notification.FLAG_GROUP_SUMMARY)) != 0) {
                return;
            }
            Bundle extras = n.extras;
            Bundle e = new Bundle();
            e.putString("package", sbn.getPackageName());
            e.putString("title", extras == null ? null : str(extras.getCharSequence(
                    Notification.EXTRA_TITLE)));
            CharSequence text = extras == null ? null : extras.getCharSequence(
                    Notification.EXTRA_BIG_TEXT);
            if (TextUtils.isEmpty(text) && extras != null) {
                text = extras.getCharSequence(Notification.EXTRA_TEXT);
            }
            e.putString("content", str(text));
            handler.post(() -> listener.onTriggered(getType(), e));
        };
        mNm.addNotificationPostedListener(mListener);
    }

    private static String str(CharSequence cs) { return cs == null ? null : cs.toString(); }

    @Override
    public void stop() {
        if (mNm != null && mListener != null) mNm.removeNotificationPostedListener(mListener);
        mListener = null;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        String pkg = AutomationParams.getString(spec.params, "package", "");
        if (!TextUtils.isEmpty(pkg) && !pkg.equals(event.getString("package"))) return false;
        return AutomationSmsReceivedTriggerMonitor.containsKeyword(
                        AutomationParams.getString(spec.params, "title", ""), event.getString("title"))
                && AutomationSmsReceivedTriggerMonitor.containsKeyword(
                        AutomationParams.getString(spec.params, "content", ""),
                        event.getString("content"));
    }
}
