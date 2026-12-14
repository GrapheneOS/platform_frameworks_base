package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Param "durationMs" (default 500). */
public class AutomationVibrateActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_VIBRATE; }

    @Override public String getRequiredPermission() { return "android.permission.VIBRATE"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Vibrate").setCategory("Device")
                .addInt("durationMs", "Duration (milliseconds)")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        long ms = Math.max(50, Math.min(10_000, AutomationParams.getLong(params, "durationMs", 500)));
        Vibrator v = context.getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, "No vibrator");
        }
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        return AutomationResult.success();
    }
}
