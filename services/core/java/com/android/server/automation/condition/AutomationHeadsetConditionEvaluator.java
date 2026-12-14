package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;

/** Param "kind": 0 any headphones, 1 wired only, 2 Bluetooth only. */
public class AutomationHeadsetConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_HEADSET; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Headphones are connected").setCategory("Sound")
                .addEnum("kind", "Type", "Any headphones", "Wired", "Bluetooth")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        int kind = AutomationParams.getInt(params, "kind", 0);
        AudioManager am = context.getSystemService(AudioManager.class);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                    if (kind != 2) return true;
                    break;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                    if (kind != 1) return true;
                    break;
                default:
                    break;
            }
        }
        return false;
    }
}
