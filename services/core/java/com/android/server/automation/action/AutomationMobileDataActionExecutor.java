package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.telephony.TelephonyManager;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationMobileDataActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_MOBILE_DATA; }

    @Override public String getRequiredPermission() { return "android.permission.MODIFY_PHONE_STATE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn mobile data on/off").setCategory("Connectivity")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", context.getSystemService(TelephonyManager.class).isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER));
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            context.getSystemService(TelephonyManager.class).setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, on);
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
            context.getSystemService(TelephonyManager.class).setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, on);
        } catch (RuntimeException ignored) {
        }
    }
}
