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

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;

import com.android.systemui.res.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Records audio from the microphone, started and stopped by pressing the power button twice. The
 * recording is saved in the user's Recordings folder. The settings of the recording are in
 * Settings > System > Gestures > Press power button twice.
 */
public class AudioRecordService extends Service {
    private static final String TAG = "AudioRecordService";

    public static final String ACTION_TOGGLE = "com.android.systemui.audiorecord.TOGGLE";
    public static final String ACTION_STOP = "com.android.systemui.audiorecord.STOP";

    /** Settings.Secure keys, written by Settings. Keep in sync with Settings. */
    public static final String KEY_FOLDER = "audio_record_folder";
    public static final String KEY_QUALITY = "audio_record_quality";
    public static final String KEY_MAX_SIZE_MB = "audio_record_max_size_mb";
    public static final String KEY_MAX_MINUTES = "audio_record_max_minutes";

    private static final String CHANNEL_ID = "audio_record";
    private static final int NOTIF_ID_RECORDING = 0x41524543;
    private static final int NOTIF_ID_RESULT = 0x41524544;
    private static final String BASE_FOLDER = "Recordings";

    private MediaRecorder mRecorder;
    private ParcelFileDescriptor mFd;
    private Uri mUri;
    private ContentResolver mResolver;
    private boolean mRecording;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        final String action = intent != null ? intent.getAction() : null;
        createChannel();
        // A foreground service that was started with startForegroundService has to call
        // startForeground quickly, also when it is going to stop.
        startForeground(NOTIF_ID_RECORDING, buildRecordingNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        if (ACTION_STOP.equals(action) || (ACTION_TOGGLE.equals(action) && mRecording)) {
            stopRecording(true);
        } else if (!mRecording) {
            if (!startRecording()) {
                stopRecording(false);
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mRecording) {
            stopRecording(true);
        }
        super.onDestroy();
    }

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                getString(R.string.audio_record_channel_name),
                NotificationManager.IMPORTANCE_LOW));
    }

    private Notification buildRecordingNotification() {
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, AudioRecordService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic_26dp)
                .setContentTitle(getString(R.string.audio_record_notification_title))
                .setOngoing(true)
                .setUsesChronometer(true)
                .setWhen(System.currentTimeMillis())
                .addAction(new Notification.Action.Builder(null,
                        getString(R.string.audio_record_stop), stop).build())
                .build();
    }

    private static String sanitizeFolder(String folder) {
        if (folder == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String part : folder.split("[/\\\\]")) {
            String p = part.trim();
            if (p.isEmpty() || p.equals(".") || p.equals("..")) {
                continue;
            }
            p = p.replaceAll("[^\\p{L}\\p{N} ._-]", "_");
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(p);
        }
        return sb.toString();
    }

    private boolean startRecording() {
        try {
            final Context userContext = createContextAsUser(
                    UserHandle.of(ActivityManager.getCurrentUser()), 0);
            mResolver = userContext.getContentResolver();
            final String folder = sanitizeFolder(Settings.Secure.getStringForUser(
                    getContentResolver(), KEY_FOLDER, UserHandle.USER_CURRENT));
            final int quality = Settings.Secure.getIntForUser(getContentResolver(), KEY_QUALITY, 1,
                    UserHandle.USER_CURRENT);
            final int maxMb = Settings.Secure.getIntForUser(getContentResolver(),
                    KEY_MAX_SIZE_MB, 0, UserHandle.USER_CURRENT);
            final int maxMinutes = Settings.Secure.getIntForUser(getContentResolver(),
                    KEY_MAX_MINUTES, 0, UserHandle.USER_CURRENT);

            final String name = "audio-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date()) + ".m4a";
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4");
            values.put(MediaStore.Audio.Media.RELATIVE_PATH,
                    folder.isEmpty() ? BASE_FOLDER : BASE_FOLDER + "/" + folder);
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);
            mUri = mResolver.insert(
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    values);
            if (mUri == null) {
                throw new IllegalStateException("can't create the file");
            }
            mFd = mResolver.openFileDescriptor(mUri, "w");

            final int bitRate;
            final int sampleRate;
            switch (quality) {
                case 0:
                    bitRate = 32_000;
                    sampleRate = 16_000;
                    break;
                case 2:
                    bitRate = 128_000;
                    sampleRate = 44_100;
                    break;
                case 3:
                    bitRate = 192_000;
                    sampleRate = 48_000;
                    break;
                default:
                    bitRate = 64_000;
                    sampleRate = 44_100;
            }

            mRecorder = new MediaRecorder(this);
            mRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mRecorder.setAudioChannels(1);
            mRecorder.setAudioSamplingRate(sampleRate);
            mRecorder.setAudioEncodingBitRate(bitRate);
            if (maxMb > 0) {
                mRecorder.setMaxFileSize(maxMb * 1024L * 1024L);
            }
            if (maxMinutes > 0) {
                mRecorder.setMaxDuration(maxMinutes * 60 * 1000);
            }
            mRecorder.setOutputFile(mFd.getFileDescriptor());
            mRecorder.setOnInfoListener((mr, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED
                        || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                    stopRecording(true);
                }
            });
            mRecorder.prepare();
            mRecorder.start();
            mRecording = true;
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Can't start the audio recording", e);
            discard();
            showResult(getString(R.string.audio_record_failed), null);
            return false;
        }
    }

    private void discard() {
        releaseRecorder();
        if (mUri != null && mResolver != null) {
            try {
                mResolver.delete(mUri, null, null);
            } catch (Exception e) {
                Log.w(TAG, "Can't delete the unfinished file", e);
            }
        }
        mUri = null;
    }

    private void releaseRecorder() {
        if (mRecorder != null) {
            try {
                mRecorder.release();
            } catch (Exception e) {
                Log.w(TAG, "release", e);
            }
            mRecorder = null;
        }
        if (mFd != null) {
            try {
                mFd.close();
            } catch (Exception e) {
                Log.w(TAG, "close", e);
            }
            mFd = null;
        }
    }

    private void stopRecording(boolean save) {
        if (mRecording) {
            mRecording = false;
            boolean ok = true;
            try {
                mRecorder.stop();
            } catch (RuntimeException e) {
                // nothing was recorded
                Log.w(TAG, "stop", e);
                ok = false;
            }
            releaseRecorder();
            if (ok && save && mUri != null) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Audio.Media.IS_PENDING, 0);
                mResolver.update(mUri, values, null, null);
                showResult(getString(R.string.audio_record_saved), mUri);
            } else {
                discard();
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void showResult(String text, Uri uri) {
        createChannel();
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic_26dp)
                .setContentTitle(text)
                .setAutoCancel(true);
        if (uri != null) {
            Intent view = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "audio/mp4")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            b.setContentIntent(PendingIntent.getActivity(this, 0, view,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        getSystemService(NotificationManager.class).notifyAsUser(null, NOTIF_ID_RESULT,
                b.build(), UserHandle.of(ActivityManager.getCurrentUser()));
    }
}
