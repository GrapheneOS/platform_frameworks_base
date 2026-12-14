package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;

import java.util.Calendar;

/** Params "from" and "to" (minutes since midnight). Windows that cross midnight are supported. */
public class AutomationTimeWindowConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_TIME_WINDOW; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Time is between").setCategory("Time")
                .addMinutes("from", "From (HH:MM)")
                .addMinutes("to", "To (HH:MM)")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        int from = AutomationParams.getInt(params, "from", 0);
        int to = AutomationParams.getInt(params, "to", 0);
        Calendar c = Calendar.getInstance();
        int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        if (from == to) return true;
        if (from < to) return now >= from && now < to;
        return now >= from || now < to;   // crosses midnight, e.g. 22:00 - 07:00
    }
}
