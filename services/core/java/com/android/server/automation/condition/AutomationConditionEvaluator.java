package com.android.server.automation.condition;

import android.app.automation.AutomationTypeDescriptor;
import android.content.Context;
import android.os.Bundle;

/** One leaf condition: checks the current device state and returns true or false. */
public interface AutomationConditionEvaluator {
    /** Type string, e.g. AutomationTypes.CONDITION_CHARGING. */
    String getType();

    /** Label and parameters for the UI. */
    AutomationTypeDescriptor getDescriptor();

    /** Must be fast and must not block for long. */
    boolean evaluate(Context context, Bundle params);
}
