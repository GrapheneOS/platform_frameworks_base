package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.app.KeyguardManager;

/** Param "expected" (boolean, default true). */
public class AutomationDeviceLockedConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_DEVICE_LOCKED; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Device is locked").setCategory("Device")
                .addBoolean("expected", "Must be locked")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
