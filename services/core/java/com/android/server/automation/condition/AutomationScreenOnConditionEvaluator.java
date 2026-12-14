package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.PowerManager;

/** Param "expected" (boolean, default true). */
public class AutomationScreenOnConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_SCREEN_ON; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Screen is on").setCategory("Device")
                .addBoolean("expected", "Must be on")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = context.getSystemService(PowerManager.class).isInteractive();
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
