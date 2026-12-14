package com.android.server.automation.action;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

/** Param "percent" 0-100. Switches brightness to manual mode. */
public class AutomationBrightnessActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BRIGHTNESS; }

    @Override public String getRequiredPermission() { return "android.permission.WRITE_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set screen brightness").setCategory("Display")
                .addInt("percent", "Brightness percent (0-100)")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        ContentResolver cr = context.getContentResolver();
        int pct = Math.max(0, Math.min(100, AutomationParams.getInt(params, "percent", 50)));
        params.putInt("_prevBrightness", Settings.System.getIntForUser(cr,
                Settings.System.SCREEN_BRIGHTNESS, 128, UserHandle.USER_CURRENT));
        params.putInt("_prevMode", Settings.System.getIntForUser(cr,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, UserHandle.USER_CURRENT));
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS,
                Math.max(1, 255 * pct / 100), UserHandle.USER_CURRENT);
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prevBrightness")) return;
        ContentResolver cr = context.getContentResolver();
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS,
                AutomationParams.getInt(params, "_prevBrightness", 128), UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                AutomationParams.getInt(params, "_prevMode", 0), UserHandle.USER_CURRENT);
    }
}
