package com.android.server.automation.condition;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.media.AudioManager;

/** Params "stream" (media, ring, alarm, notification, call), "op" (at or above / at or below), "percent". */
public class AutomationVolumeLevelConditionEvaluator implements AutomationConditionEvaluator {
    @Override public String getType() { return AutomationTypes.CONDITION_VOLUME_LEVEL; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_CONDITION)
                .setLabel("Volume level").setCategory("Sound")
                .addEnum("stream", "Stream", "Media", "Ring", "Alarm", "Notification", "Call")
                .addEnum("op", "Level is", "At or above", "At or below")
                .addInt("percent", "Volume percent (0-100)")
                .build();
    }

    @Override
    public boolean evaluate(Context context, Bundle params) {
        int[] streams = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM,
                AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL};
        int i = AutomationParams.getInt(params, "stream", 0);
        int stream = streams[Math.max(0, Math.min(streams.length - 1, i))];
        AudioManager am = context.getSystemService(AudioManager.class);
        int pct = am.getStreamVolume(stream) * 100 / Math.max(1, am.getStreamMaxVolume(stream));
        int threshold = AutomationParams.getInt(params, "percent", 50);
        return AutomationParams.getInt(params, "op", 0) == 0 ? pct >= threshold : pct <= threshold;
    }
}
