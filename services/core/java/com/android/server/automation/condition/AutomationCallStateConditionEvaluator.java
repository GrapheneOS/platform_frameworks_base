package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.telephony.TelephonyManager;

/** Param "state": 0 idle (no call), 1 ringing, 2 in a call. */
public class AutomationCallStateConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_CALL_STATE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Phone call state").setCategory("Device")
                .addEnum("state", "State", "No call", "Ringing", "In a call")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        // CALL_STATE_IDLE = 0, CALL_STATE_RINGING = 1, CALL_STATE_OFFHOOK = 2
        return tm.getCallState() == AutomationParams.getInt(params, "state", 0);
    }
}
