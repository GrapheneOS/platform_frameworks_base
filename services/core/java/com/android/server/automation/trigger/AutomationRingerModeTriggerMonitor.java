package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.media.AudioManager;
/** Fires when the ringer mode changes. Param "mode": 0 any, 1 silent, 2 vibrate, 3 normal. */
public class AutomationRingerModeTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_RINGER_MODE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Ringer mode changes").setCategory("Sound")
                .addEnum("mode", "Changes to", "Any mode", "Silent", "Vibrate", "Normal")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        Bundle e = new Bundle();
        // AudioManager.RINGER_MODE_SILENT = 0, VIBRATE = 1, NORMAL = 2
        e.putInt("mode", intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1));
        return e;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int want = AutomationParams.getInt(spec.params, "mode", 0);
        return want == 0 || event.getInt("mode") == want - 1;
    }
}
