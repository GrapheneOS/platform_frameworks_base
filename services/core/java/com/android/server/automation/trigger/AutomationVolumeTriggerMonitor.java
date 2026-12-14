package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Bundle;

/**
 * Fires when a stream volume changes.
 * Params: "stream" 0 media, 1 ring, 2 alarm, 3 notification, 4 call;
 *         "op" 0 any change, 1 rises to or above, 2 drops to or below; "percent" threshold.
 */
public class AutomationVolumeTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    static final int[] STREAMS = {
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM,
            AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL,
    };

    @Override public String getType() { return AutomationTypes.TRIGGER_VOLUME; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Volume changes").setCategory("Sound")
                .addEnum("stream", "Stream", "Media", "Ring", "Alarm", "Notification", "Call")
                .addEnum("op", "When", "Any change", "Rises to or above", "Drops to or below")
                .addInt("percent", "Volume percent (0-100)")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(AudioManager.VOLUME_CHANGED_ACTION);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        int stream = intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1);
        int value = intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_VALUE, -1);
        int prev = intent.getIntExtra(AudioManager.EXTRA_PREV_VOLUME_STREAM_VALUE, -1);
        if (stream < 0 || value < 0 || value == prev) return null;
        int max = Math.max(1, context.getSystemService(AudioManager.class).getStreamMaxVolume(stream));
        Bundle e = new Bundle();
        e.putInt("stream", stream);
        e.putInt("percent", value * 100 / max);
        e.putInt("prevPercent", prev < 0 ? -1 : prev * 100 / max);
        return e;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int i = AutomationParams.getInt(spec.params, "stream", 0);
        int stream = STREAMS[Math.max(0, Math.min(STREAMS.length - 1, i))];
        if (event.getInt("stream") != stream) return false;
        int op = AutomationParams.getInt(spec.params, "op", 0);
        int threshold = AutomationParams.getInt(spec.params, "percent", 50);
        int cur = event.getInt("percent");
        int prev = event.getInt("prevPercent");
        if (op == 1) return cur >= threshold && (prev < 0 || prev < threshold);
        if (op == 2) return cur <= threshold && (prev < 0 || prev > threshold);
        return true;
    }
}
