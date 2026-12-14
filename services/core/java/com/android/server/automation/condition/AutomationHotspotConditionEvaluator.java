package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.net.wifi.WifiManager;

/** Param "expected" (boolean, default true). */
public class AutomationHotspotConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_HOTSPOT; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Hotspot is on").setCategory("Connectivity")
                .addBoolean("expected", "Must be on")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        boolean actual = context.getSystemService(WifiManager.class).isWifiApEnabled();
        return actual == AutomationParams.getBoolean(params, "expected", true);
    }
}
