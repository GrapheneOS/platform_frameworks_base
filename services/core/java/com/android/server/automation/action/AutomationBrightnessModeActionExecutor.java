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

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationBrightnessModeActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BRIGHTNESS_MODE; }

    @Override public String getRequiredPermission() { return "android.permission.WRITE_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn auto brightness on/off").setCategory("Display")
                .addBoolean("enabled", "Auto brightness on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", Settings.System.getIntForUser(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0, UserHandle.USER_CURRENT) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            Settings.System.putIntForUser(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    on ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    UserHandle.USER_CURRENT);
            return AutomationResult.success();
        } catch (RuntimeException e) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, e.toString());
        }
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prev")) return;
        boolean on = AutomationParams.getBoolean(params, "_prev", false);
        try {
            Settings.System.putIntForUser(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    on ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    UserHandle.USER_CURRENT);
        } catch (RuntimeException ignored) {
        }
    }
}
