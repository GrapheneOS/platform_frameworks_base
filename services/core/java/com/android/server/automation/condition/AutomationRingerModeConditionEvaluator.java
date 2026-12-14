package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.media.AudioManager;

/** Param "mode": 0 silent, 1 vibrate, 2 normal (AudioManager.RINGER_MODE_*). */
public class AutomationRingerModeConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_RINGER_MODE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Ringer mode is").setCategory("Sound")
                .addEnum("mode", "Mode", "Silent", "Vibrate", "Normal")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        return context.getSystemService(AudioManager.class).getRingerModeInternal()
                == AutomationParams.getInt(params, "mode", AudioManager.RINGER_MODE_NORMAL);
    }
}
