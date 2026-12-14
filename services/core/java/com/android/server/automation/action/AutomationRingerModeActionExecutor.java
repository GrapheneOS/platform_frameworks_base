package com.android.server.automation.action;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.media.AudioManager;
import android.os.Bundle;

/** Param "mode": 0 silent, 1 vibrate, 2 normal (same numbers as AudioManager.RINGER_MODE_*). */
public class AutomationRingerModeActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_RINGER_MODE; }

    @Override public String getRequiredPermission() { return "android.permission.MODIFY_AUDIO_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set ringer mode").setCategory("Sound")
                .addEnum("mode", "Mode", "Silent", "Vibrate", "Normal")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        AudioManager am = context.getSystemService(AudioManager.class);
        params.putInt("_prev", am.getRingerModeInternal());
        am.setRingerModeInternal(AutomationParams.getInt(params, "mode", AudioManager.RINGER_MODE_VIBRATE));
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (AutomationParams.has(params, "_prev")) {
            context.getSystemService(AudioManager.class)
                    .setRingerModeInternal(AutomationParams.getInt(params, "_prev", AudioManager.RINGER_MODE_NORMAL));
        }
    }
}
