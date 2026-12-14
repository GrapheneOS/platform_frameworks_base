package com.android.server.automation.action;

import android.app.NotificationManager;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;

/**
 * Param "mode": 0 off, 1 priority only, 2 total silence, 3 alarms only
 * (same numbers as Settings.Global.ZEN_MODE_*). setZenMode is a hidden API.
 */
public class AutomationDndActionExecutor implements AutomationActionExecutor {
    private static final String REASON = "Automation";

    @Override public String getType() { return AutomationTypes.ACTION_DND; }

    @Override public String getRequiredPermission() { return "android.permission.ACCESS_NOTIFICATION_POLICY"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set Do Not Disturb").setCategory("Sound")
                .addEnum("mode", "Mode", "Off", "Priority only", "Total silence", "Alarms only")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        int mode = AutomationParams.getInt(params, "mode", 1);
        int prev = Settings.Global.getInt(context.getContentResolver(), Settings.Global.ZEN_MODE, 0);
        params.putInt("_prev", prev);
        context.getSystemService(NotificationManager.class).setZenMode(mode, null, REASON);
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (AutomationParams.has(params, "_prev")) {
            context.getSystemService(NotificationManager.class)
                    .setZenMode(AutomationParams.getInt(params, "_prev", 0), null, REASON);
        }
    }
}
