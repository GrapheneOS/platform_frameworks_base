package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;

/** Param "command": 0 play/pause, 1 play, 2 pause, 3 next track, 4 previous track, 5 stop. */
public class AutomationMediaActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_MEDIA; }

    @Override public String getRequiredPermission() { return null; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Control media playback").setCategory("Sound")
                .addEnum("command", "Command", "Play/Pause", "Play", "Pause", "Next track",
                        "Previous track", "Stop")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        int i = AutomationParams.getInt(params, "command", 0);
        int key = KEYS[Math.max(0, Math.min(KEYS.length - 1, i))];
        AudioManager am = context.getSystemService(AudioManager.class);
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0));
        return AutomationResult.success();
    }

    private static final int[] KEYS = {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_STOP,
    };
}
