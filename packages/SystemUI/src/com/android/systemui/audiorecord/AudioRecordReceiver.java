/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.audiorecord;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives the broadcast that GestureLauncherService sends when the power button is pressed twice
 * and the chosen action is "Audio recording", and starts or stops the recording.
 */
public class AudioRecordReceiver extends BroadcastReceiver {
    public static final String ACTION_TOGGLE_AUDIO_RECORDING =
            "com.android.systemui.action.TOGGLE_AUDIO_RECORDING";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_TOGGLE_AUDIO_RECORDING.equals(intent.getAction())) {
            context.startForegroundService(new Intent(context, AudioRecordService.class)
                    .setAction(AudioRecordService.ACTION_TOGGLE));
        }
    }
}
