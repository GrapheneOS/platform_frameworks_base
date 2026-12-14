package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.BatteryManager;
import android.os.Bundle;

/** Params "op": 0 at or below, 1 at or above; "value": percent. */
public class AutomationBatteryLevelConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_BATTERY_LEVEL; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Battery level").setCategory("Device")
                .addEnum("op", "Level is", "At or below", "At or above")
                .addInt("value", "Percent")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        BatteryManager bm = context.getSystemService(BatteryManager.class);
        int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        int value = AutomationParams.getInt(params, "value", 50);
        return AutomationParams.getInt(params, "op", 0) == 0 ? level <= value : level >= value;
    }
}
