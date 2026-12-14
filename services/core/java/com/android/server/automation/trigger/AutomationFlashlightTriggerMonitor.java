package com.android.server.automation.trigger;

import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.os.Handler;
import android.util.Slog;

import java.util.HashMap;
import java.util.Map;

/** Fires when the flashlight (torch) is turned on or off. Param "state" like other on/off triggers. */
public class AutomationFlashlightTriggerMonitor extends AutomationTriggerMonitor {
    private static final String TAG = "AutomationFlashlight";

    private CameraManager mCameraManager;
    private CameraManager.TorchCallback mCallback;
    // The callback reports the current state right after registration; remember it so
    // only real changes fire.
    private final Map<String, Boolean> mLast = new HashMap<>();

    @Override public String getType() { return AutomationTypes.TRIGGER_FLASHLIGHT; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Flashlight turns on/off").setCategory("Device")
                .addEnum("state", "When", "Any change", "Turned on", "Turned off")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mLast.clear();
        mCameraManager = context.getSystemService(CameraManager.class);
        mCallback = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String cameraId, boolean enabled) {
                Boolean prev = mLast.put(cameraId, enabled);
                if (prev == null || prev == enabled) return;
                Bundle e = new Bundle();
                e.putBoolean("on", enabled);
                listener.onTriggered(getType(), e);
            }
        };
        try {
            mCameraManager.registerTorchCallback(mCallback, handler);
        } catch (RuntimeException e) {
            Slog.w(TAG, "Cannot listen to torch changes", e);
        }
    }

    @Override
    public void stop() {
        if (mCameraManager != null && mCallback != null) {
            mCameraManager.unregisterTorchCallback(mCallback);
        }
        mCallback = null;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return AutomationBroadcastTriggerMonitor.matchOnOff(spec, event);
    }
}
