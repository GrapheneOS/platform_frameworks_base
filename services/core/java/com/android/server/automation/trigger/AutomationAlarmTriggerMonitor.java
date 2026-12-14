package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Bundle;
import android.os.Handler;

import java.util.List;

/**
 * Fires when an alarm (or timer) starts ringing and when it stops, whichever clock app plays it:
 * the sound is watched, not the app. Stopping means it was dismissed, snoozed or timed out.
 * Params: "event" 0 starts ringing, 1 stops (dismissed or snoozed).
 */
public class AutomationAlarmTriggerMonitor extends AutomationTriggerMonitor {
    /** Wait this long before reporting, to ride over short pauses between rings. */
    private static final long START_SETTLE_MS = 300;
    private static final long STOP_SETTLE_MS = 1500;

    private AudioManager mAudio;
    private Handler mHandler;
    private AudioManager.AudioPlaybackCallback mCallback;
    private boolean mRinging;
    private boolean mReported;
    private Runnable mPending;

    @Override public String getType() { return AutomationTypes.TRIGGER_ALARM; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Alarm ringing / dismissed").setCategory("Device")
                .addEnum("event", "When", "Alarm starts ringing", "Alarm dismissed or snoozed")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mHandler = handler;
        mAudio = context.getSystemService(AudioManager.class);
        mReported = isAlarmPlaying(mAudio.getActivePlaybackConfigurations());
        mRinging = mReported;
        mCallback = new AudioManager.AudioPlaybackCallback() {
            @Override
            public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                boolean ringing = isAlarmPlaying(configs);
                if (ringing == mRinging) return;
                mRinging = ringing;
                if (mPending != null) mHandler.removeCallbacks(mPending);
                mPending = () -> {
                    mPending = null;
                    if (mRinging == mReported) return;   // it was only a short pause
                    mReported = mRinging;
                    Bundle e = new Bundle();
                    e.putBoolean("ringing", mReported);
                    listener.onTriggered(getType(), e);
                };
                mHandler.postDelayed(mPending, ringing ? START_SETTLE_MS : STOP_SETTLE_MS);
            }
        };
        mAudio.registerAudioPlaybackCallback(mCallback, handler);
    }

    private static boolean isAlarmPlaying(List<AudioPlaybackConfiguration> configs) {
        if (configs == null) return false;
        for (AudioPlaybackConfiguration c : configs) {
            AudioAttributes attrs = c.getAudioAttributes();
            if (attrs != null && attrs.getUsage() == AudioAttributes.USAGE_ALARM
                    && c.getPlayerState() == AudioPlaybackConfiguration.PLAYER_STATE_STARTED) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void stop() {
        if (mAudio != null && mCallback != null) mAudio.unregisterAudioPlaybackCallback(mCallback);
        if (mHandler != null && mPending != null) mHandler.removeCallbacks(mPending);
        mCallback = null;
        mPending = null;
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        boolean ringing = event.getBoolean("ringing");
        return AutomationParams.getInt(spec.params, "event", 0) == 0 ? ringing : !ringing;
    }
}
