package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;

/** Param "enabled" (boolean). Remembers the previous state for rollback. */
public class AutomationFlashlightActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_FLASHLIGHT; }

    @Override public String getRequiredPermission() { return "android.permission.CAMERA"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Turn flashlight on/off").setCategory("Device")
                .addBoolean("enabled", "Turn on")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        try {
            params.putBoolean("_prev", false);
            boolean on = AutomationParams.getBoolean(params, "enabled", true);
            setTorch(context, on);
            return AutomationResult.success();
        } catch (RuntimeException e) {
            return AutomationResult.failure(AutomationErrorCodes.INTERNAL, e.toString());
        }
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prev")) return;
        boolean on = AutomationParams.getBoolean(params, "_prev", false);
        try {
            setTorch(context, on);
        } catch (RuntimeException ignored) {
        }
    }

    private static void setTorch(Context context, boolean on) {
        CameraManager cm = context.getSystemService(CameraManager.class);
        try {
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) {
                    cm.setTorchMode(id, on);
                    return;
                }
            }
        } catch (CameraAccessException e) {
            throw new IllegalStateException("Camera not available: " + e.getMessage());
        }
        throw new IllegalStateException("No camera with a flash");
    }
}
