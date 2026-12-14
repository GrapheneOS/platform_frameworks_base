package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.PowerManager;

/** Param "expected" (boolean, default true). */
public class AutomationBatterySaverConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_BATTERY_SAVER; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Battery saver is on").setCategory("Device")
                .addBoolean("expected", "Must be on")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = context.getSystemService(PowerManager.class).isPowerSaveMode();
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
