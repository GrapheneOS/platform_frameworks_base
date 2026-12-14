package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.telephony.SmsManager;
import java.util.ArrayList;

/** Params "number" and "message". */
public class AutomationSendSmsActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_SEND_SMS; }

    @Override public String getRequiredPermission() { return "android.permission.SEND_SMS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Send an SMS").setCategory("Call & SMS")
                .addContact("number", "Phone number")
                .addString("message", "Message")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        String number = AutomationParams.getString(params, "number", "").trim();
        String message = AutomationParams.getString(params, "message", "");
        if (number.isEmpty() || message.isEmpty()) {
            return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, "Number and message are required");
        }
        SmsManager sms = context.getSystemService(SmsManager.class);
        ArrayList<String> parts = sms.divideMessage(message);
        if (parts.size() > 1) {
            sms.sendMultipartTextMessage(number, null, parts, null, null);
        } else {
            sms.sendTextMessage(number, null, message, null, null);
        }
        return AutomationResult.success();
    }
}
