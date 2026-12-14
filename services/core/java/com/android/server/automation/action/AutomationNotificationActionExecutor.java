package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.UserHandle;

/** Params "title" and "text". Posted by the system on the "Automation" channel. */
public class AutomationNotificationActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_NOTIFICATION; }

    @Override public String getRequiredPermission() { return null; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Show a notification").setCategory("Apps")
                .addString("title", "Title")
                .addString("text", "Text")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "Automation",
                NotificationManager.IMPORTANCE_DEFAULT));
        int ruleId = AutomationParams.getInt(params, AutomationTypes.EXTRA_RULE_ID, 0);
        Notification n = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.android.internal.R.drawable.ic_settings)
                .setContentTitle(AutomationParams.getString(params, "title", "Automation"))
                .setContentText(AutomationParams.getString(params, "text", ""))
                .setAutoCancel(true)
                .build();
        nm.notifyAsUser(TAG, ruleId, n, UserHandle.CURRENT);
        return AutomationResult.success();
    }

    private static final String TAG = "automation";
    private static final String CHANNEL_ID = "automation_rules";
}
