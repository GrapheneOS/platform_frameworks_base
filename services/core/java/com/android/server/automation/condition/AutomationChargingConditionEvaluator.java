package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.BatteryManager;
import android.os.Bundle;

/** Param "expected" (boolean, default true): true = must be charging, false = must not be. */
public class AutomationChargingConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_CHARGING; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Device is charging").setCategory("Device")
                .addBoolean("expected", "Must be charging")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean charging = context.getSystemService(BatteryManager.class).isCharging();
        return charging == AutomationParams.getBoolean(params, "expected", true);
    }
}
