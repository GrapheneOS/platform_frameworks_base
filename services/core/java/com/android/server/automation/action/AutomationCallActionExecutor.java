package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.net.Uri;
import android.telecom.TelecomManager;

/** Param "number". */
public class AutomationCallActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_CALL; }

    @Override public String getRequiredPermission() { return "android.permission.CALL_PHONE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Make a phone call").setCategory("Call & SMS")
                .addContact("number", "Phone number")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        String number = AutomationParams.getString(params, "number", "").trim();
        if (number.isEmpty()) {
            return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, "Phone number is empty");
        }
        context.getSystemService(TelecomManager.class)
                .placeCall(Uri.fromParts("tel", number, null), new Bundle());
        return AutomationResult.success();
    }
}
