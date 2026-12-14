package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.app.UiModeManager;

/** Param "mode": 0 off, 1 on, 2 automatic. */
public class AutomationDarkModeActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_DARK_MODE; }

    @Override public String getRequiredPermission() { return "android.permission.MODIFY_DAY_NIGHT_MODE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set dark mode").setCategory("Display")
                .addEnum("mode", "Dark mode", "Off", "On", "Automatic")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        UiModeManager um = context.getSystemService(UiModeManager.class);
        params.putInt("_prev", um.getNightMode());
        um.setNightMode(toNightMode(AutomationParams.getInt(params, "mode", 1)));
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (AutomationParams.has(params, "_prev")) {
            context.getSystemService(UiModeManager.class)
                    .setNightMode(AutomationParams.getInt(params, "_prev", UiModeManager.MODE_NIGHT_NO));
        }
    }

    private static int toNightMode(int choice) {
        if (choice == 0) return UiModeManager.MODE_NIGHT_NO;
        if (choice == 2) return UiModeManager.MODE_NIGHT_AUTO;
        return UiModeManager.MODE_NIGHT_YES;
    }
}
