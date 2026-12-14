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
import android.os.UserHandle;
import android.provider.Settings;

/**
 * Detects single and double taps on the back of the device using the linear accelerometer (or
 * high-pass filtered accelerometer) with gyroscope motion rejection, and dispatches the actions
 * chosen in Settings > Graphium > Gestures ({@link Settings.Secure#BACK_TAP_SINGLE_ACTION},
 * {@link Settings.Secure#BACK_TAP_DOUBLE_ACTION}).
 *
 * Sensors are only registered while the screen is interactive and at least one action is enabled.
 */
class BackTapGestureDetector implements SensorEventListener {
    // Shared gesture action IDs (0..4 match ShakeGestureDetector for full compatibility)
    static final int ACTION_NONE = 0;
    static final int ACTION_FLASHLIGHT = 1;
    static final int ACTION_SCREENSHOT = 2;
    static final int ACTION_CAMERA = 3;
    static final int ACTION_LOCK = 4;
    static final int ACTION_MEDIA_PLAY_PAUSE = 5;
    static final int ACTION_MEDIA_NEXT = 6;
    static final int ACTION_NOTIFICATIONS = 7;
    static final int ACTION_QUICK_SETTINGS = 8;
    static final int ACTION_RECENTS = 9;
    static final int ACTION_HOME = 10;
    static final int ACTION_BACK = 11;
    static final int ACTION_DND = 12;
    static final int ACTION_RINGER_TOGGLE = 13;
    static final int ACTION_VOLUME_PANEL = 14;
    static final int ACTION_ASSISTANT = 15;

    /**
     * Maps sensitivity 1..10 to minimum Z-axis linear acceleration impulse (m/s^2):
     * 1 = 8.5 m/s^2 (firm tap), 5 = 5.9 m/s^2 (balanced), 10 = 2.65 m/s^2 (light tap).
     */
    private static float tapThreshold(int sensitivity) {
        final int clamped = Math.max(1, Math.min(10, sensitivity));
        return 8.5f - (clamped - 1) * 0.65f;
    }

    /** Z-axis impulse must dominate total acceleration to reject lateral shakes. */
    private static final float Z_DOMINANCE_MIN = 0.62f;
    /** Instantaneous delta-Z fraction required so slow tilts/lifts do not trigger. */
    private static final float JERK_FRACTION = 0.65f;
    /** Maximum angular speed (rad/s) allowed around a tap; suppresses shakes and twists. */
    private static final float MAX_GYRO_RAD_S = 2.8f;
    private static final long GYRO_QUIET_MS = 220L;

    /** Minimum gap between two distinct taps (filters out single-tap ring/rebound). */
    private static final long MIN_TAP_GAP_MS = 120L;
    /** Maximum gap between 1st and 2nd tap to count as a double tap. */
    private static final long DOUBLE_TAP_WINDOW_MS = 450L;
    /** Cooldown after firing an action (also ignores haptic feedback vibration). */
    private static final long COOLDOWN_MS = 650L;

    interface Actions {
        void onBackTap(int action, boolean isDoubleTap);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Actions mActions;
    private final SensorManager mSensorManager;

    private boolean mInteractive = true;
    private boolean mRegistered;
    private boolean mUsingRawAccel;

    private int mSingleAction = ACTION_NONE;
    private int mDoubleAction = ACTION_NONE;
    private float mThreshold = tapThreshold(5);

    // High-pass filter state when falling back to raw TYPE_ACCELEROMETER
    private final float[] mGravity = new float[3];
    private boolean mGravityInit;

    private float mPrevLinZ;
    private boolean mHasPrevZ;
    private long mLastHighGyroMs;
    private long mLastTapMs;
    private long mLastFiredMs;
    private boolean mWaitingForSecondTap;

    private final Runnable mClearSecondTap = () -> mWaitingForSecondTap = false;

    private final Runnable mPendingSingleTap = this::firePendingSingleTap;

    private void firePendingSingleTap() {
        mWaitingForSecondTap = false;
        final long now = SystemClock.elapsedRealtime();
        if (now - mLastFiredMs < COOLDOWN_MS) return;
        final int action = ExtSettings.BACK_TAP_SINGLE_ACTION.get(mContext);
        if (action != ACTION_NONE) {
            mLastFiredMs = now;
            mActions.onBackTap(action, false);
        }
    }

    BackTapGestureDetector(Context context, Handler handler, Actions actions) {
        mContext = context;
        mHandler = handler;
        mActions = actions;
        mSensorManager = context.getSystemService(SensorManager.class);

        final ContentObserver observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                update();
            }
        };
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.BACK_TAP_SINGLE_ACTION), false,
                observer, UserHandle.USER_ALL);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.BACK_TAP_DOUBLE_ACTION), false,
                observer, UserHandle.USER_ALL);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.BACK_TAP_SENSITIVITY), false,
                observer, UserHandle.USER_ALL);
        update();
    }

    void setInteractive(boolean interactive) {
        mInteractive = interactive;
        update();
    }

    private void update() {
        mHandler.post(() -> {
            mSingleAction = ExtSettings.BACK_TAP_SINGLE_ACTION.get(mContext);
            mDoubleAction = ExtSettings.BACK_TAP_DOUBLE_ACTION.get(mContext);
            mThreshold = tapThreshold(ExtSettings.BACK_TAP_SENSITIVITY.get(mContext));
            final boolean want = mInteractive
                    && (mSingleAction != ACTION_NONE || mDoubleAction != ACTION_NONE);
            if (want == mRegistered || mSensorManager == null) return;
            if (want) {
                Sensor linear = mSensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
                if (linear != null) {
                    mUsingRawAccel = false;
                } else {
                    linear = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                    if (linear == null) return;
                    mUsingRawAccel = true;
                }
                resetState();
                mRegistered = mSensorManager.registerListener(
                        this, linear, SensorManager.SENSOR_DELAY_GAME, mHandler);
                if (mRegistered) {
                    final Sensor gyro = mSensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
                    if (gyro != null) {
                        mSensorManager.registerListener(
                                this, gyro, SensorManager.SENSOR_DELAY_GAME, mHandler);
                    }
                }
            } else {
                mHandler.removeCallbacks(mPendingSingleTap);
                mHandler.removeCallbacks(mClearSecondTap);
                mSensorManager.unregisterListener(this);
                mRegistered = false;
                resetState();
            }
        });
    }

    private void resetState() {
        mGravityInit = false;
        mHasPrevZ = false;
        mPrevLinZ = 0f;
        mWaitingForSecondTap = false;
        mHandler.removeCallbacks(mPendingSingleTap);
        mHandler.removeCallbacks(mClearSecondTap);
    }

    @Override
    public void onSensorChanged(SensorEvent ev) {
        final int type = ev.sensor.getType();
        final long now = SystemClock.elapsedRealtime();

        if (type == Sensor.TYPE_GYROSCOPE) {
            final float gx = ev.values[0], gy = ev.values[1], gz = ev.values[2];
            final double mag = Math.sqrt(gx * gx + gy * gy + gz * gz);
            if (mag > MAX_GYRO_RAD_S) {
                mLastHighGyroMs = now;
            }
            return;
        }

        final float lx, ly, lz;
        if (mUsingRawAccel && type == Sensor.TYPE_ACCELEROMETER) {
            if (!mGravityInit) {
                mGravity[0] = ev.values[0];
                mGravity[1] = ev.values[1];
                mGravity[2] = ev.values[2];
                mGravityInit = true;
                return;
            }
            final float alpha = 0.85f;
            mGravity[0] = alpha * mGravity[0] + (1f - alpha) * ev.values[0];
            mGravity[1] = alpha * mGravity[1] + (1f - alpha) * ev.values[1];
            mGravity[2] = alpha * mGravity[2] + (1f - alpha) * ev.values[2];
            lx = ev.values[0] - mGravity[0];
            ly = ev.values[1] - mGravity[1];
            lz = ev.values[2] - mGravity[2];
        } else if (!mUsingRawAccel && type == Sensor.TYPE_LINEAR_ACCELERATION) {
            lx = ev.values[0];
            ly = ev.values[1];
            lz = ev.values[2];
        } else {
            return;
        }

        final float deltaZ = mHasPrevZ ? Math.abs(lz - mPrevLinZ) : 0f;
        mPrevLinZ = lz;
        mHasPrevZ = true;

        // Suppress during cooldown, single-tap rebound, or active rotation/shaking
        if (now - mLastFiredMs < COOLDOWN_MS) return;
        if (now - mLastTapMs < MIN_TAP_GAP_MS) return;
        if (now - mLastHighGyroMs < GYRO_QUIET_MS) return;

        final float absZ = Math.abs(lz);
        if (absZ < mThreshold) return;
        if (deltaZ < mThreshold * JERK_FRACTION) return;

        final double total = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (total <= 0.001 || (absZ / total) < Z_DOMINANCE_MIN) return;

        // Valid crisp back-tap impulse detected!
        onTapDetected(now);
    }

    private void onTapDetected(long now) {
        final int singleAction = mSingleAction;
        final int doubleAction = mDoubleAction;

        if (doubleAction == ACTION_NONE) {
            // Only single tap configured -> fire immediately
            mLastTapMs = now;
            if (singleAction != ACTION_NONE) {
                mLastFiredMs = now;
                mActions.onBackTap(singleAction, false);
            }
            return;
        }

        if (mWaitingForSecondTap && (now - mLastTapMs) <= DOUBLE_TAP_WINDOW_MS) {
            // Second tap arrived within double-tap window!
            mHandler.removeCallbacks(mPendingSingleTap);
            mHandler.removeCallbacks(mClearSecondTap);
            mWaitingForSecondTap = false;
            mLastTapMs = now;
            mLastFiredMs = now;
            mActions.onBackTap(doubleAction, true);
            return;
        }

        // First tap of a potential double tap
        mLastTapMs = now;
        mWaitingForSecondTap = true;
        mHandler.removeCallbacks(mPendingSingleTap);
        mHandler.removeCallbacks(mClearSecondTap);
        if (singleAction != ACTION_NONE) {
            mHandler.postDelayed(mPendingSingleTap, DOUBLE_TAP_WINDOW_MS);
        } else {
            // Only double tap configured -> clear pending window after timeout
            mHandler.postDelayed(mClearSecondTap, DOUBLE_TAP_WINDOW_MS);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
