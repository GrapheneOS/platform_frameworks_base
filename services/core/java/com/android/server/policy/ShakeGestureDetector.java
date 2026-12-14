package com.android.server.policy;

import android.content.Context;
import android.database.ContentObserver;
import android.ext.settings.ExtSettings;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Detects shaking the phone and runs the action chosen in Settings > System > Gestures
 * ({@link Settings.Secure#SHAKE_GESTURE_ACTION}). The accelerometer is only registered while the
 * screen is on and an action is set.
 */
class ShakeGestureDetector implements SensorEventListener {
    static final int ACTION_NONE = 0;
    static final int ACTION_FLASHLIGHT = 1;
    static final int ACTION_SCREENSHOT = 2;
    static final int ACTION_CAMERA = 3;
    static final int ACTION_LOCK = 4;

    /**
     * Tuned with the Shake test app on a Pixel 10 (20 shakes and 30 s of normal movement): a
     * shake gives one strong jolt (25 to 65 m/s^2 beyond gravity) and a second one above about
     * 11, while walking and pocketing never went above 12.3. So a shake is a strong jolt plus
     * at least one more jolt within the window. Sensitivity 1..10 maps the strong jolt from 30
     * down to 15.6 m/s^2; the other jolts need 45% of that.
     */
    private static float strongThreshold(int sensitivity) {
        return 30f - (Math.max(1, Math.min(10, sensitivity)) - 1) * 1.6f;
    }
    private static final float JOLT_FRACTION = 0.45f;
    private static final int JOLTS_REQUIRED = 2;
    private static final long WINDOW_MS = 1500;
    private static final long MIN_JERK_GAP_MS = 100;
    private static final long COOLDOWN_MS = 2000;

    interface Actions {
        void onShake(int action);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Actions mActions;
    private final SensorManager mSensorManager;
    private boolean mInteractive = true;
    private boolean mRegistered;

    private long mFirstJerk;
    private long mLastJerk;
    private long mLastFired;
    private int mJerks;
    private float mStrong = strongThreshold(5);
    private boolean mSawStrong;

    ShakeGestureDetector(Context context, Handler handler, Actions actions) {
        mContext = context;
        mHandler = handler;
        mActions = actions;
        mSensorManager = context.getSystemService(SensorManager.class);
        final ContentObserver observer = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) { update(); }
        };
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.SHAKE_GESTURE_ACTION), false,
                observer, android.os.UserHandle.USER_ALL);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.SHAKE_GESTURE_SENSITIVITY), false,
                observer, android.os.UserHandle.USER_ALL);
        update();
    }

    void setInteractive(boolean interactive) {
        mInteractive = interactive;
        update();
    }

    private void update() {
        mHandler.post(() -> {
            mStrong = strongThreshold(ExtSettings.SHAKE_GESTURE_SENSITIVITY.get(mContext));
            final boolean want = mInteractive
                    && ExtSettings.SHAKE_GESTURE_ACTION.get(mContext) != ACTION_NONE;
            if (want == mRegistered || mSensorManager == null) return;
            if (want) {
                final Sensor accel = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (accel == null) return;
                mJerks = 0;
                mRegistered = mSensorManager.registerListener(this, accel,
                        SensorManager.SENSOR_DELAY_GAME, mHandler);
            } else {
                mSensorManager.unregisterListener(this);
                mRegistered = false;
            }
        });
    }

    @Override
    public void onSensorChanged(SensorEvent ev) {
        final float x = ev.values[0], y = ev.values[1], z = ev.values[2];
        final double force = Math.abs(Math.sqrt(x * x + y * y + z * z)
                - SensorManager.GRAVITY_EARTH);
        if (force < mStrong * JOLT_FRACTION) return;
        final long now = SystemClock.elapsedRealtime();
        if (now - mLastFired < COOLDOWN_MS || now - mLastJerk < MIN_JERK_GAP_MS) return;
        if (mJerks == 0 || now - mFirstJerk > WINDOW_MS) {
            mJerks = 0;
            mSawStrong = false;
            mFirstJerk = now;
        }
        mLastJerk = now;
        mJerks++;
        if (force >= mStrong) mSawStrong = true;
        if (mJerks >= JOLTS_REQUIRED && mSawStrong) {
            mJerks = 0;
            mSawStrong = false;
            mLastFired = now;
            final int action = ExtSettings.SHAKE_GESTURE_ACTION.get(mContext);
            if (action != ACTION_NONE) mActions.onShake(action);
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
