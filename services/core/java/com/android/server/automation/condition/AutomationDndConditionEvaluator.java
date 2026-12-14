package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.app.NotificationManager;

/** Param "mode": 0 off, 1 priority only, 2 total silence, 3 alarms only (Settings.Global.ZEN_MODE_*). */
public class AutomationDndConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_DND; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Do Not Disturb is").setCategory("Sound")
                .addEnum("mode", "Mode", "Off", "Priority only", "Total silence", "Alarms only")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        return context.getSystemService(NotificationManager.class).getZenMode()
                == AutomationParams.getInt(params, "mode", 0);
    }
}
