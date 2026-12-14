package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

/** Param "timeout": index into 15 s, 30 s, 1 min, 2 min, 5 min, 10 min, 30 min. */
public class AutomationScreenTimeoutActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_SCREEN_TIMEOUT; }

    @Override public String getRequiredPermission() { return "android.permission.WRITE_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set screen timeout").setCategory("Display")
                .addEnum("timeout", "Timeout", "15 seconds", "30 seconds", "1 minute", "2 minutes",
                        "5 minutes", "10 minutes", "30 minutes")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        int i = AutomationParams.getInt(params, "timeout", 1);
        int ms = TIMEOUTS[Math.max(0, Math.min(TIMEOUTS.length - 1, i))];
        params.putInt("_prev", Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.SCREEN_OFF_TIMEOUT, 30_000, UserHandle.USER_CURRENT));
        Settings.System.putIntForUser(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT,
                ms, UserHandle.USER_CURRENT);
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (AutomationParams.has(params, "_prev")) {
            Settings.System.putIntForUser(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT,
                    AutomationParams.getInt(params, "_prev", 30_000), UserHandle.USER_CURRENT);
        }
    }

    private static final int[] TIMEOUTS = {15_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000};
}
