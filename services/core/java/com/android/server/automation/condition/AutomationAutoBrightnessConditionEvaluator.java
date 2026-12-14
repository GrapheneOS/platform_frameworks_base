package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

/** Param "expected" (boolean, default true). */
public class AutomationAutoBrightnessConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_AUTO_BRIGHTNESS; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Auto brightness is on").setCategory("Display")
                .addBoolean("expected", "Must be on")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = Settings.System.getIntForUser(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0, UserHandle.USER_CURRENT)
                == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
