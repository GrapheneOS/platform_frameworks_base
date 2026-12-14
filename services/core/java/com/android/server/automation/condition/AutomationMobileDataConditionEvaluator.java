package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.telephony.TelephonyManager;

/** Param "expected" (boolean, default true). */
public class AutomationMobileDataConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_MOBILE_DATA; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Mobile data is on").setCategory("Connectivity")
                .addBoolean("expected", "Must be on")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = context.getSystemService(TelephonyManager.class).isDataEnabled();
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
