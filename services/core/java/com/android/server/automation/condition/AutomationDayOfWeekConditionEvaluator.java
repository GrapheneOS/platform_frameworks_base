package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import java.util.Calendar;

/** Param "daysMask": bit 0 = Sunday ... bit 6 = Saturday (127 = every day). */
public class AutomationDayOfWeekConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_DAY_OF_WEEK; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Day of the week").setCategory("Time")
                .addInt("daysMask", "Days")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        int mask = AutomationParams.getInt(params, "daysMask", 127);
        int day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK); // SUNDAY = 1
        return (mask & (1 << (day - 1))) != 0;
    }
}
