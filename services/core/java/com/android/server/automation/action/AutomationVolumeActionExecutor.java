package com.android.server.automation.action;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.media.AudioManager;
import android.os.Bundle;

/** Params "stream": 0 media, 1 ring, 2 alarm, 3 notification; "percent" 0-100. */
public class AutomationVolumeActionExecutor implements AutomationActionExecutor {
    private static final int[] STREAMS = {
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING,
            AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_VOICE_CALL};

    @Override public String getType() { return AutomationTypes.ACTION_VOLUME; }

    @Override public String getRequiredPermission() { return "android.permission.MODIFY_AUDIO_SETTINGS"; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Set volume").setCategory("Sound")
                .addEnum("stream", "Stream", "Media", "Ring", "Alarm", "Notification", "Call")
                .addInt("percent", "Volume percent (0-100)")
                .build();
    }

    private static int streamOf(Bundle params) {
        int i = AutomationParams.getInt(params, "stream", 0);
        return STREAMS[Math.max(0, Math.min(STREAMS.length - 1, i))];
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        AudioManager am = context.getSystemService(AudioManager.class);
        int stream = streamOf(params);
        int pct = Math.max(0, Math.min(100, AutomationParams.getInt(params, "percent", 50)));
        params.putInt("_prev", am.getStreamVolume(stream));
        am.setStreamVolume(stream, am.getStreamMaxVolume(stream) * pct / 100, 0);
        return AutomationResult.success();
    }

    @Override
    public void rollback(Context context, Bundle params) {
        if (!AutomationParams.has(params, "_prev")) return;
        context.getSystemService(AudioManager.class)
                .setStreamVolume(streamOf(params), AutomationParams.getInt(params, "_prev", 0), 0);
    }
}
