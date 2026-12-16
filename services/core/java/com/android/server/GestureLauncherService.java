/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.server;

import static android.service.quickaccesswallet.Flags.launchWalletOptionOnPowerDoubleTap;
import static android.service.quickaccesswallet.Flags.launchWalletViaSysuiCallbacks;

import static com.android.internal.R.integer.config_defaultMinEmergencyGestureTapDurationMillis;

import android.annotation.Hide;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.ext.settings.ExtSettings;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.SensorPrivacyManager;
import android.hardware.SensorPrivacyManagerInternal;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.TetheringManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.os.PowerManager.WakeLock;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.service.quickaccesswallet.QuickAccessWalletClient;
import android.telephony.TelephonyManager;
import android.util.MutableBoolean;
import android.util.Slog;
import android.view.KeyEvent;
import android.widget.Toast;

import com.android.internal.R;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.logging.MetricsLogger;
import com.android.internal.logging.UiEvent;
import com.android.internal.logging.UiEventLogger;
import com.android.internal.logging.UiEventLoggerImpl;
import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.internal.os.BackgroundThread;
import com.android.server.statusbar.StatusBarManagerInternal;
import com.android.server.wm.WindowManagerInternal;

import java.util.ArrayList;
import java.util.List;

/**
 * The service that listens for gestures detected in sensor firmware and starts the intent
 * accordingly.
 */
@Hide
public class GestureLauncherService extends SystemService {
    private static final boolean DBG = false;
    private static final boolean DBG_CAMERA_LIFT = false;
    private static final String TAG = "GestureLauncherService";

    /**
     * Time in milliseconds in which the power button must be pressed twice so it will be considered
     * as a camera launch.
     */
    @VisibleForTesting static final long POWER_DOUBLE_TAP_MAX_TIME_MS = 300;


    /**
     * Interval in milliseconds in which the power button must be depressed in succession to be
     * considered part of an extended sequence of taps. Note that this is a looser threshold than
     * the camera launch gesture, because the purpose of this threshold is to measure the
     * frequency of consecutive taps, for evaluation for future gestures.
     */
    @VisibleForTesting static final long POWER_SHORT_TAP_SEQUENCE_MAX_INTERVAL_MS = 500;

    /**
     * Number of taps required to launch emergency gesture ui.
     */
    private static final int EMERGENCY_GESTURE_POWER_TAP_COUNT_THRESHOLD = 5;

    /**
     * Default value of the power button "cooldown" period after the Emergency gesture is triggered.
     * See {@link Settings.Global#EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS}
     */
    private static final int EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS_DEFAULT = 3000;

    /**
     * Maximum value of the power button "cooldown" period after the Emergency gesture is triggered.
     * The value read from {@link Settings.Global#EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS}
     * is capped at this maximum.
     */
    @VisibleForTesting
    static final int EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS_MAX = 5000;

    /** Configuration value indicating double tap power gesture is disabled. */
    @VisibleForTesting static final int DOUBLE_TAP_POWER_DISABLED_MODE = 0;

    /** Configuration value indicating double tap power gesture should launch camera. */
    @VisibleForTesting static final int DOUBLE_TAP_POWER_LAUNCH_CAMERA_MODE = 1;

    /**
     * Configuration value indicating double tap power gesture should launch one of many target
     * actions.
     */
    @VisibleForTesting static final int DOUBLE_TAP_POWER_MULTI_TARGET_MODE = 2;

    /** Indicates camera launch is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_CAMERA_ON_DOUBLE_TAP_POWER = 0;

    /** Indicates wallet launch is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_WALLET_ON_DOUBLE_TAP_POWER = 1;

    /** Indicates flashlight toggle is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_FLASHLIGHT_ON_DOUBLE_TAP_POWER = 2;

    /** Indicates lockdown mode activation is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_LOCKDOWN_ON_DOUBLE_TAP_POWER = 3;

    /** Indicates the profile (user) selector is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_USER_SWITCHER_ON_DOUBLE_TAP_POWER = 4;

    /** Indicates audio recording is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_AUDIO_RECORD_ON_DOUBLE_TAP_POWER = 5;

    /** Indicates the shutdown confirmation is selected as target action for multi target double tap power. */
    @VisibleForTesting static final int LAUNCH_SHUTDOWN_ON_DOUBLE_TAP_POWER = 6;

    /** SystemUI starts or stops the audio recording when it gets this broadcast (needs CREATE_USERS). */
    private static final String ACTION_TOGGLE_AUDIO_RECORDING =
            "com.android.systemui.action.TOGGLE_AUDIO_RECORDING";

    /** How long after the double press the profile selector dialog is requested. */
    private static final long USER_SWITCHER_DIALOG_DELAY_MS = 800;

    /** SystemUI shows its user switcher dialog when it gets this broadcast (needs CREATE_USERS). */
    private static final String ACTION_LAUNCH_USER_SWITCHER_DIALOG =
            "com.android.systemui.action.LAUNCH_USER_SWITCHER_DIALOG";

    /** Number of taps required to launch the double tap shortcut (either camera or wallet). */
    public static final int DOUBLE_POWER_TAP_COUNT_THRESHOLD = 2;

    /** Bundle to send with PendingIntent to grant background activity start privileges. */
    private static final Bundle GRANT_BACKGROUND_START_PRIVILEGES =
            ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                    .toBundle();

    private final QuickAccessWalletClient mQuickAccessWalletClient;

    /** The listener that receives the gesture event. */
    private final GestureEventListener mGestureListener = new GestureEventListener();
    private final CameraLiftTriggerEventListener mCameraLiftTriggerListener =
            new CameraLiftTriggerEventListener();

    private Sensor mCameraLaunchSensor;
    private Sensor mCameraLiftTriggerSensor;
    private Context mContext;
    private final MetricsLogger mMetricsLogger;
    private PowerManager mPowerManager;

    private WindowManagerInternal mWindowManagerInternal;

    /** The wake lock held when a gesture is detected. */
    private WakeLock mWakeLock;
    private boolean mCameraLaunchRegistered;
    private boolean mCameraLiftRegistered;
    private int mUserId;

    // Below are fields used for event logging only.
    /** Elapsed real time when the camera gesture is turned on. */
    private long mCameraGestureOnTimeMs = 0L;

    /** Elapsed real time when the last camera gesture was detected. */
    private long mCameraGestureLastEventTime = 0L;

    /**
     * How long the sensor 1 has been turned on since camera launch sensor was
     * subscribed to and when the last camera launch gesture was detected.
     * <p>Sensor 1 is the main sensor used to detect camera launch gesture.</p>
     */
    private long mCameraGestureSensor1LastOnTimeMs = 0L;

    /**
     * If applicable, how long the sensor 2 has been turned on since camera
     * launch sensor was subscribed to and when the last camera launch
     * gesture was detected.
     * <p>Sensor 2 is the secondary sensor used to detect camera launch gesture.
     * This is optional and if only sensor 1 is used for detect camera launch
     * gesture, this value would always be 0.</p>
     */
    private long mCameraGestureSensor2LastOnTimeMs = 0L;

    /**
     * Extra information about the event when the last camera launch gesture
     * was detected.
     */
    private int mCameraLaunchLastEventExtra = 0;

    /**
     * Whether camera double tap power button gesture is currently enabled;
     */
    private boolean mCameraDoubleTapPowerEnabled;

    /** Whether wallet double tap power button gesture is currently enabled. */
    private boolean mWalletDoubleTapPowerEnabled;

    /** Whether flashlight double tap power button gesture is currently enabled. */
    private boolean mFlashlightDoubleTapPowerEnabled;
    private boolean mLockdownDoubleTapPowerEnabled;
    private boolean mUserSwitcherDoubleTapPowerEnabled;
    private boolean mAudioRecordDoubleTapPowerEnabled;
    private boolean mShutdownDoubleTapPowerEnabled;

    /**
     * Whether emergency gesture is currently enabled
     */
    private boolean mEmergencyGestureEnabled;

    /**
     * Power button cooldown period in milliseconds, after emergency gesture is triggered. A zero
     * value means the cooldown period is disabled.
     */
    private int mEmergencyGesturePowerButtonCooldownPeriodMs;

    private long mLastPowerDown;
    private long mFirstPowerDown;
    private long mLastEmergencyGestureTriggered;
    private int mPowerButtonConsecutiveTaps;
    private int mPowerButtonSlowConsecutiveTaps;
    private final UiEventLogger mUiEventLogger;

    private boolean mHasFeatureWatch;

    @VisibleForTesting
    public enum GestureLauncherEvent implements UiEventLogger.UiEventEnum {
        @UiEvent(doc = "The user lifted the device just the right way to launch the camera.")
        GESTURE_CAMERA_LIFT(658),

        @UiEvent(doc = "The user wiggled the device just the right way to launch the camera.")
        GESTURE_CAMERA_WIGGLE(659),

        @UiEvent(doc = "The user double-tapped power quickly enough to launch the camera.")
        GESTURE_CAMERA_DOUBLE_TAP_POWER(660),

        @UiEvent(doc = "The user multi-tapped power quickly enough to signal an emergency.")
        GESTURE_EMERGENCY_TAP_POWER(661),

        @UiEvent(doc = "The user double-tapped power quickly enough to launch the wallet.")
        GESTURE_WALLET_DOUBLE_TAP_POWER(2236),

        @UiEvent(doc = "The user double-tapped power quickly enough to toggle the flashlight.")
        GESTURE_FLASHLIGHT_DOUBLE_TAP_POWER(2237),

        @UiEvent(doc = "The user double-tapped power quickly enough to activate lockdown mode.")
        GESTURE_LOCKDOWN_DOUBLE_TAP_POWER(2238),

        @UiEvent(doc = "The user double-tapped power quickly enough to open the profile selector.")
        GESTURE_USER_SWITCHER_DOUBLE_TAP_POWER(2239),

        @UiEvent(doc = "The user double-tapped power quickly enough to start or stop an audio recording.")
        GESTURE_AUDIO_RECORD_DOUBLE_TAP_POWER(2240),

        @UiEvent(doc = "The user double-tapped power quickly enough to open the shutdown confirmation.")
        GESTURE_SHUTDOWN_DOUBLE_TAP_POWER(2241);

        private final int mId;

        GestureLauncherEvent(int id) {
            mId = id;
        }

        @Override
        public int getId() {
            return mId;
        }
    }

    public GestureLauncherService(Context context) {
        this(context, new MetricsLogger(),
                QuickAccessWalletClient.create(context), new UiEventLoggerImpl());
    }

    @VisibleForTesting
    public GestureLauncherService(Context context, MetricsLogger metricsLogger,
            QuickAccessWalletClient quickAccessWalletClient, UiEventLogger uiEventLogger) {
        super(context);
        mContext = context;
        mMetricsLogger = metricsLogger;
        mQuickAccessWalletClient = quickAccessWalletClient;
        mUiEventLogger = uiEventLogger;
    }

    @Override
    public void onStart() {
        LocalServices.addService(GestureLauncherService.class, this);
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase == PHASE_THIRD_PARTY_APPS_CAN_START) {
            Resources resources = mContext.getResources();
            if (!isGestureLauncherEnabled(resources)) {
                if (DBG) Slog.d(TAG, "Gesture launcher is disabled in system properties.");
                return;
            }

            mWindowManagerInternal = LocalServices.getService(WindowManagerInternal.class);
            mPowerManager = (PowerManager) mContext.getSystemService(
                    Context.POWER_SERVICE);
            mWakeLock = mPowerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "GestureLauncherService");
            updateCameraRegistered();
            updateCameraDoubleTapPowerEnabled();
            if (launchWalletOptionOnPowerDoubleTap()) {
                updateWalletDoubleTapPowerEnabled();
                updateFlashlightDoubleTapPowerEnabled();
                updateLockdownDoubleTapPowerEnabled();
                updateUserSwitcherDoubleTapPowerEnabled();
                updateAudioRecordDoubleTapPowerEnabled();
                updateShutdownDoubleTapPowerEnabled();
            }
            updateEmergencyGestureEnabled();
            updateEmergencyGesturePowerButtonCooldownPeriodMs();

            mUserId = ActivityManager.getCurrentUser();
            mContext.registerReceiver(mUserReceiver, new IntentFilter(Intent.ACTION_USER_SWITCHED));
            registerContentObservers();
            // The lockdown mode Quick Settings tile (SystemUI) switches lockdown mode with this.
            mContext.registerReceiverAsUser(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    BackgroundThread.getHandler().post(GestureLauncherService.this::toggleLockdownMode);
                }
            }, UserHandle.ALL, new IntentFilter(ACTION_TOGGLE_LOCKDOWN_MODE),
                    android.Manifest.permission.STATUS_BAR_SERVICE, null);

            mHasFeatureWatch =
                    mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        }
    }

    private void registerContentObservers() {
        if (launchWalletOptionOnPowerDoubleTap()) {
            mContext.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(
                            Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED),
                    false, mSettingObserver, mUserId);
            mContext.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(
                            Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE),
                    false, mSettingObserver, mUserId);
        }
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.CAMERA_GESTURE_DISABLED),
                false, mSettingObserver, mUserId);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(
                        Settings.Secure.CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED),
                false, mSettingObserver, mUserId);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.CAMERA_LIFT_TRIGGER_ENABLED),
                false, mSettingObserver, mUserId);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.EMERGENCY_GESTURE_ENABLED),
                false, mSettingObserver, mUserId);
        mContext.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(
                        Settings.Global.EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS),
                false, mSettingObserver, mUserId);
    }

    private void updateCameraRegistered() {
        Resources resources = mContext.getResources();
        if (isCameraLaunchSettingEnabled(mContext, mUserId)) {
            registerCameraLaunchGesture(resources);
        } else {
            unregisterCameraLaunchGesture();
        }

        if (isCameraLiftTriggerSettingEnabled(mContext, mUserId)) {
            registerCameraLiftTrigger(resources);
        } else {
            unregisterCameraLiftTrigger();
        }
    }

    @VisibleForTesting
    void updateCameraDoubleTapPowerEnabled() {
        boolean enabled = isCameraDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mCameraDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateWalletDoubleTapPowerEnabled() {
        boolean enabled = isWalletDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mWalletDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateFlashlightDoubleTapPowerEnabled() {
        boolean enabled = isFlashlightDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mFlashlightDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateShutdownDoubleTapPowerEnabled() {
        boolean enabled = isShutdownDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mShutdownDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateAudioRecordDoubleTapPowerEnabled() {
        boolean enabled = isAudioRecordDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mAudioRecordDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateUserSwitcherDoubleTapPowerEnabled() {
        boolean enabled = isUserSwitcherDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mUserSwitcherDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateLockdownDoubleTapPowerEnabled() {
        boolean enabled = isLockdownDoubleTapPowerSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mLockdownDoubleTapPowerEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateEmergencyGestureEnabled() {
        boolean enabled = isEmergencyGestureSettingEnabled(mContext, mUserId);
        synchronized (this) {
            mEmergencyGestureEnabled = enabled;
        }
    }

    @VisibleForTesting
    void updateEmergencyGesturePowerButtonCooldownPeriodMs() {
        int cooldownPeriodMs = getEmergencyGesturePowerButtonCooldownPeriodMs(mContext, mUserId);
        synchronized (this) {
            mEmergencyGesturePowerButtonCooldownPeriodMs = cooldownPeriodMs;
        }
    }

    private void unregisterCameraLaunchGesture() {
        if (mCameraLaunchRegistered) {
            mCameraLaunchRegistered = false;
            mCameraGestureOnTimeMs = 0L;
            mCameraGestureLastEventTime = 0L;
            mCameraGestureSensor1LastOnTimeMs = 0;
            mCameraGestureSensor2LastOnTimeMs = 0;
            mCameraLaunchLastEventExtra = 0;

            SensorManager sensorManager = (SensorManager) mContext.getSystemService(
                    Context.SENSOR_SERVICE);
            sensorManager.unregisterListener(mGestureListener);
        }
    }

    /**
     * Registers for the camera launch gesture.
     */
    private void registerCameraLaunchGesture(Resources resources) {
        if (mCameraLaunchRegistered) {
            return;
        }
        mCameraGestureOnTimeMs = SystemClock.elapsedRealtime();
        mCameraGestureLastEventTime = mCameraGestureOnTimeMs;
        SensorManager sensorManager = (SensorManager) mContext.getSystemService(
                Context.SENSOR_SERVICE);
        int cameraLaunchGestureId = resources.getInteger(
                com.android.internal.R.integer.config_cameraLaunchGestureSensorType);
        if (cameraLaunchGestureId != -1) {
            mCameraLaunchRegistered = false;
            String sensorName = resources.getString(
                com.android.internal.R.string.config_cameraLaunchGestureSensorStringType);
            mCameraLaunchSensor = sensorManager.getDefaultSensor(
                    cameraLaunchGestureId,
                    true /*wakeUp*/);

            // Compare the camera gesture string type to that in the resource file to make
            // sure we are registering the correct sensor. This is redundant check, it
            // makes the code more robust.
            if (mCameraLaunchSensor != null) {
                if (sensorName.equals(mCameraLaunchSensor.getStringType())) {
                    mCameraLaunchRegistered = sensorManager.registerListener(mGestureListener,
                            mCameraLaunchSensor, 0);
                } else {
                    String message = String.format("Wrong configuration. Sensor type and sensor "
                            + "string type don't match: %s in resources, %s in the sensor.",
                            sensorName, mCameraLaunchSensor.getStringType());
                    throw new RuntimeException(message);
                }
            }
            if (DBG) Slog.d(TAG, "Camera launch sensor registered: " + mCameraLaunchRegistered);
        } else {
            if (DBG) Slog.d(TAG, "Camera launch sensor is not specified.");
        }
    }

    private void unregisterCameraLiftTrigger() {
        if (mCameraLiftRegistered) {
            mCameraLiftRegistered = false;

            SensorManager sensorManager = (SensorManager) mContext.getSystemService(
                    Context.SENSOR_SERVICE);
            sensorManager.cancelTriggerSensor(mCameraLiftTriggerListener, mCameraLiftTriggerSensor);
        }
    }

    /**
     * Registers for the camera lift trigger.
     */
    private void registerCameraLiftTrigger(Resources resources) {
        if (mCameraLiftRegistered) {
            return;
        }
        SensorManager sensorManager = (SensorManager) mContext.getSystemService(
                Context.SENSOR_SERVICE);
        int cameraLiftTriggerId = resources.getInteger(
                com.android.internal.R.integer.config_cameraLiftTriggerSensorType);
        if (cameraLiftTriggerId != -1) {
            mCameraLiftRegistered = false;
            String sensorName = resources.getString(
                com.android.internal.R.string.config_cameraLiftTriggerSensorStringType);
            mCameraLiftTriggerSensor = sensorManager.getDefaultSensor(
                    cameraLiftTriggerId,
                    true /*wakeUp*/);

            // Compare the camera lift trigger string type to that in the resource file to make
            // sure we are registering the correct sensor. This is redundant check, it
            // makes the code more robust.
            if (mCameraLiftTriggerSensor != null) {
                if (sensorName.equals(mCameraLiftTriggerSensor.getStringType())) {
                    mCameraLiftRegistered = sensorManager.requestTriggerSensor(mCameraLiftTriggerListener,
                            mCameraLiftTriggerSensor);
                } else {
                    String message = String.format("Wrong configuration. Sensor type and sensor "
                            + "string type don't match: %s in resources, %s in the sensor.",
                            sensorName, mCameraLiftTriggerSensor.getStringType());
                    throw new RuntimeException(message);
                }
            }
            if (DBG) Slog.d(TAG, "Camera lift trigger sensor registered: " + mCameraLiftRegistered);
        } else {
            if (DBG) Slog.d(TAG, "Camera lift trigger sensor is not specified.");
        }
    }

    public static boolean isCameraLaunchSettingEnabled(Context context, int userId) {
        return isCameraLaunchEnabled(context.getResources())
                && (Settings.Secure.getIntForUser(context.getContentResolver(),
                        Settings.Secure.CAMERA_GESTURE_DISABLED, 0, userId) == 0);
    }

    /** Checks if camera should be launched on double press of the power button. */
    public static boolean isCameraDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return isCameraDoubleTapPowerEnabled(context.getResources())
                    && (Settings.Secure.getIntForUser(context.getContentResolver(),
                    Settings.Secure.CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED, 0, userId) == 0);
        }

        final int doubleTapPowerGestureSettingMode = getDoubleTapPowerGestureMode(
                context.getResources());

        return switch (doubleTapPowerGestureSettingMode) {
            case DOUBLE_TAP_POWER_LAUNCH_CAMERA_MODE -> Settings.Secure.getIntForUser(
                    context.getContentResolver(),
                    Settings.Secure.CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED, 0, userId) == 0;
            case DOUBLE_TAP_POWER_MULTI_TARGET_MODE ->
                    isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                            && getDoubleTapPowerGestureAction(context, userId)
                            == LAUNCH_CAMERA_ON_DOUBLE_TAP_POWER;
            default -> false;
        };
    }

    /** Checks if wallet should be launched on double tap of the power button. */
    public static boolean isWalletDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_WALLET_ON_DOUBLE_TAP_POWER;
    }

    /** Checks if flashlight should be toggled on double tap of the power button. */
    public static boolean isFlashlightDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_FLASHLIGHT_ON_DOUBLE_TAP_POWER;
    }

    /** Checks if lockdown mode should be activated on double tap of the power button. */
    public static boolean isLockdownDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_LOCKDOWN_ON_DOUBLE_TAP_POWER;
    }

    /** Checks if the shutdown confirmation should open on double tap of the power button. */
    public static boolean isShutdownDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_SHUTDOWN_ON_DOUBLE_TAP_POWER;
    }

    /** Checks if audio recording should start or stop on double tap of the power button. */
    public static boolean isAudioRecordDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_AUDIO_RECORD_ON_DOUBLE_TAP_POWER;
    }

    /** Checks if the profile selector should open on double tap of the power button. */
    public static boolean isUserSwitcherDoubleTapPowerSettingEnabled(Context context, int userId) {
        if (!launchWalletOptionOnPowerDoubleTap()) {
            return false;
        }

        return getDoubleTapPowerGestureMode(context.getResources())
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE
                && isMultiTargetDoubleTapPowerGestureSettingEnabled(context, userId)
                && getDoubleTapPowerGestureAction(context, userId)
                == LAUNCH_USER_SWITCHER_ON_DOUBLE_TAP_POWER;
    }

    public static boolean isCameraLiftTriggerSettingEnabled(Context context, int userId) {
        return isCameraLiftTriggerEnabled(context.getResources())
                && (Settings.Secure.getIntForUser(context.getContentResolver(),
                        Settings.Secure.CAMERA_LIFT_TRIGGER_ENABLED,
                        Settings.Secure.CAMERA_LIFT_TRIGGER_ENABLED_DEFAULT, userId) != 0);
    }

    /**
     * Whether to enable emergency gesture.
     */
    public static boolean isEmergencyGestureSettingEnabled(Context context, int userId) {
        return isEmergencyGestureEnabled(context.getResources())
                && Settings.Secure.getIntForUser(context.getContentResolver(),
                Settings.Secure.EMERGENCY_GESTURE_ENABLED,
                isDefaultEmergencyGestureEnabled(context.getResources()) ? 1 : 0, userId) != 0;
    }

    /** Gets the double tap power gesture mode. */
    private static int getDoubleTapPowerGestureMode(Resources resources) {
        return resources.getInteger(R.integer.config_doubleTapPowerGestureMode);
    }

    /**
     * Whether the setting for multi target double tap power gesture is enabled.
     *
     * <p>Multi target double tap power gesture allows the user to choose one of many target actions
     * when double tapping the power button.
     * </p>
     */
    private static boolean isMultiTargetDoubleTapPowerGestureSettingEnabled(Context context,
            int userId) {
        return Settings.Secure.getIntForUser(
                context.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED,
                getDoubleTapPowerGestureMode(context.getResources())
                        == DOUBLE_TAP_POWER_MULTI_TARGET_MODE ? 1 : 0,
                userId)
                == 1;
    }

    /** Gets the selected target action for the multi target double tap power gesture.
     *
     * <p>The target actions are defined in {@link Settings.Secure#DOUBLE_TAP_POWER_BUTTON_GESTURE}.
     * </p>
     */
    private static int getDoubleTapPowerGestureAction(Context context, int userId) {
        return Settings.Secure.getIntForUser(
                context.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE,
                context.getResources().getInteger(
                        R.integer.config_doubleTapPowerGestureMultiTargetDefaultAction),
                userId);
    }

    /**
     * Gets power button cooldown period in milliseconds after emergency gesture is triggered. The
     * value is capped at a maximum
     * {@link GestureLauncherService#EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS_MAX}. If the
     * value is zero, it means the cooldown period is disabled.
     */
    @VisibleForTesting
    static int getEmergencyGesturePowerButtonCooldownPeriodMs(Context context, int userId) {
        int cooldown = Settings.Global.getInt(context.getContentResolver(),
                Settings.Global.EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS,
                EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS_DEFAULT);

        return Math.min(cooldown, EMERGENCY_GESTURE_POWER_BUTTON_COOLDOWN_PERIOD_MS_MAX);
    }

    /**
     * Whether to enable the camera launch gesture.
     */
    private static boolean isCameraLaunchEnabled(Resources resources) {
        boolean configSet = resources.getInteger(
                com.android.internal.R.integer.config_cameraLaunchGestureSensorType) != -1;
        return configSet &&
                !SystemProperties.getBoolean("gesture.disable_camera_launch", false);
    }

    @VisibleForTesting
    static boolean isCameraDoubleTapPowerEnabled(Resources resources) {
        return resources.getBoolean(
                com.android.internal.R.bool.config_cameraDoubleTapPowerGestureEnabled);
    }

    private static boolean isCameraLiftTriggerEnabled(Resources resources) {
        boolean configSet = resources.getInteger(
                com.android.internal.R.integer.config_cameraLiftTriggerSensorType) != -1;
        return configSet;
    }

    /**
     * Whether or not the emergency gesture feature is enabled by platform
     */
    private static boolean isEmergencyGestureEnabled(Resources resources) {
        return resources.getBoolean(com.android.internal.R.bool.config_emergencyGestureEnabled);
    }

    private static boolean isDefaultEmergencyGestureEnabled(Resources resources) {
        return resources.getBoolean(
                com.android.internal.R.bool.config_defaultEmergencyGestureEnabled);
    }

    /**
     * Whether GestureLauncherService should be enabled according to system properties.
     */
    public static boolean isGestureLauncherEnabled(Resources resources) {
        boolean res =
                isCameraLaunchEnabled(resources)
                        || isCameraLiftTriggerEnabled(resources)
                        || isEmergencyGestureEnabled(resources);
        if (launchWalletOptionOnPowerDoubleTap()) {
            res |= getDoubleTapPowerGestureMode(resources) != DOUBLE_TAP_POWER_DISABLED_MODE;
        } else {
            res |= isCameraDoubleTapPowerEnabled(resources);
        }
        return res;
    }

    /**
     * Whether a double press of the power button runs an action. PhoneWindowManager then holds a
     * single press back until a second one can no longer follow, so a double press doesn't turn
     * the screen off.
     */
    public synchronized boolean isDoubleTapPowerGestureEnabled() {
        return mCameraDoubleTapPowerEnabled || mWalletDoubleTapPowerEnabled
                || mFlashlightDoubleTapPowerEnabled || mLockdownDoubleTapPowerEnabled
                || mUserSwitcherDoubleTapPowerEnabled || mAudioRecordDoubleTapPowerEnabled
                || mShutdownDoubleTapPowerEnabled;
    }

    /**
     * Attempts to intercept power key down event by detecting certain gesture patterns
     *
     * @param interactive true if the event's policy contains {@code FLAG_INTERACTIVE}
     * @param outLaunched true if some action is taken as part of the key intercept (eg, app launch)
     * @return true if the key down event is intercepted
     */
    public boolean interceptPowerKeyDown(KeyEvent event, boolean interactive,
            MutableBoolean outLaunched) {
        if (mEmergencyGestureEnabled && mEmergencyGesturePowerButtonCooldownPeriodMs >= 0
                && event.getEventTime() - mLastEmergencyGestureTriggered
                < mEmergencyGesturePowerButtonCooldownPeriodMs) {
            Slog.i(TAG, String.format(
                    "Suppressing power button: within %dms cooldown period after Emergency "
                            + "Gesture. Begin=%dms, end=%dms.",
                    mEmergencyGesturePowerButtonCooldownPeriodMs,
                    mLastEmergencyGestureTriggered,
                    mLastEmergencyGestureTriggered + mEmergencyGesturePowerButtonCooldownPeriodMs));
            outLaunched.value = false;
            return true;
        }

        if (event.isLongPress()) {
            // Long presses are sent as a second key down. If the long press threshold is set lower
            // than the double tap of sequence interval thresholds, this could cause false double
            // taps or consecutive taps, so we want to ignore the long press event.
            outLaunched.value = false;
            return false;
        }
        boolean launchCamera = false;
        boolean launchWallet = false;
        boolean launchFlashlight = false;
        boolean launchLockdown = false;
        boolean launchUserSwitcher = false;
        boolean launchAudioRecord = false;
        boolean launchShutdown = false;
        boolean launchEmergencyGesture = false;
        boolean intercept = false;
        long powerTapInterval;
        synchronized (this) {
            powerTapInterval = event.getEventTime() - mLastPowerDown;
            mLastPowerDown = event.getEventTime();
            if (powerTapInterval >= POWER_SHORT_TAP_SEQUENCE_MAX_INTERVAL_MS) {
                // Tap too slow, reset consecutive tap counts.
                mFirstPowerDown  = event.getEventTime();
                mPowerButtonConsecutiveTaps = 1;
                mPowerButtonSlowConsecutiveTaps = 1;
            } else if (powerTapInterval >= POWER_DOUBLE_TAP_MAX_TIME_MS) {
                // Tap too slow for shortcuts
                mFirstPowerDown  = event.getEventTime();
                mPowerButtonConsecutiveTaps = 1;
                mPowerButtonSlowConsecutiveTaps++;
            } else {
                // Fast consecutive tap
                mPowerButtonConsecutiveTaps++;
                mPowerButtonSlowConsecutiveTaps++;
            }
            // Check if we need to launch camera or emergency gesture flows
            if (mEmergencyGestureEnabled) {
                // Commit to intercepting the powerkey event after the second "quick" tap to avoid
                // lockscreen changes between launching camera and the emergency gesture flow.
                // Since watch doesn't have camera gesture, only intercept power key event after
                // emergency gesture tap count.
                if (mPowerButtonConsecutiveTaps
                        > (mHasFeatureWatch ? EMERGENCY_GESTURE_POWER_TAP_COUNT_THRESHOLD : 1)) {
                    intercept = interactive;
                }
                if (mPowerButtonConsecutiveTaps == EMERGENCY_GESTURE_POWER_TAP_COUNT_THRESHOLD) {
                    long emergencyGestureSpentTime = event.getEventTime() - mFirstPowerDown;
                    long emergencyGestureTapDetectionMinTimeMs = Settings.Global.getInt(
                            mContext.getContentResolver(),
                            Settings.Global.EMERGENCY_GESTURE_TAP_DETECTION_MIN_TIME_MS,
                            mContext.getResources().getInteger(
                                    config_defaultMinEmergencyGestureTapDurationMillis));
                    if (emergencyGestureSpentTime <= emergencyGestureTapDetectionMinTimeMs) {
                        Slog.i(TAG, "Emergency gesture detected but it's too fast. Gesture time: "
                                + emergencyGestureSpentTime + " ms");
                        // Reset consecutive tap counts.
                        mFirstPowerDown = event.getEventTime();
                        mPowerButtonConsecutiveTaps = 1;
                        mPowerButtonSlowConsecutiveTaps = 1;
                    } else {
                        Slog.i(TAG, "Emergency gesture detected. Gesture time: "
                                + emergencyGestureSpentTime + " ms");
                        launchEmergencyGesture = true;
                        mMetricsLogger.histogram("emergency_gesture_spent_time",
                                (int) emergencyGestureSpentTime);

                    }
                }
            }
            if (mCameraDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchCamera = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mWalletDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchWallet = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mFlashlightDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchFlashlight = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mLockdownDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchLockdown = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mUserSwitcherDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchUserSwitcher = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mAudioRecordDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchAudioRecord = true;
                intercept = interactive;
            } else if (launchWalletOptionOnPowerDoubleTap()
                    && mShutdownDoubleTapPowerEnabled
                    && powerTapInterval < POWER_DOUBLE_TAP_MAX_TIME_MS
                    && mPowerButtonConsecutiveTaps == DOUBLE_POWER_TAP_COUNT_THRESHOLD) {
                launchShutdown = true;
                intercept = interactive;
            }
        }
        if (mPowerButtonConsecutiveTaps > 1 || mPowerButtonSlowConsecutiveTaps > 1) {
            Slog.i(TAG, Long.valueOf(mPowerButtonConsecutiveTaps)
                    + " consecutive power button taps detected, "
                    + Long.valueOf(mPowerButtonSlowConsecutiveTaps)
                    + " consecutive slow power button taps detected");
        }
        if (launchCamera) {
            Slog.i(TAG, "Power button double tap gesture detected, launching camera. Interval="
                    + powerTapInterval + "ms");
            launchCamera = handleCameraGesture(false /* useWakelock */,
                    StatusBarManager.CAMERA_LAUNCH_SOURCE_POWER_DOUBLE_TAP);
            if (launchCamera) {
                mMetricsLogger.action(MetricsEvent.ACTION_DOUBLE_TAP_POWER_CAMERA_GESTURE,
                        (int) powerTapInterval);
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_CAMERA_DOUBLE_TAP_POWER);
            }
        } else if (launchWallet) {
            Slog.i(TAG, "Power button double tap gesture detected, launching wallet. Interval="
                    + powerTapInterval + "ms");
            launchWallet = launchWalletViaSysuiCallbacks() ?
                    handleWalletGesture() : sendGestureTargetActivityPendingIntent();
            if (launchWallet) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_WALLET_DOUBLE_TAP_POWER);
            }
        } else if (launchFlashlight) {
            Slog.i(TAG, "Power button double tap gesture detected, toggling flashlight. Interval="
                    + powerTapInterval + "ms");
            launchFlashlight = handleFlashlightGesture();
            if (launchFlashlight) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_FLASHLIGHT_DOUBLE_TAP_POWER);
            }
        } else if (launchLockdown) {
            Slog.i(TAG, "Power button double tap gesture detected, activating lockdown. Interval="
                    + powerTapInterval + "ms");
            launchLockdown = handleLockdownGesture();
            if (launchLockdown) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_LOCKDOWN_DOUBLE_TAP_POWER);
            }
        } else if (launchUserSwitcher) {
            Slog.i(TAG, "Power button double tap gesture detected, opening the profile selector."
                    + " Interval=" + powerTapInterval + "ms");
            launchUserSwitcher = handleUserSwitcherGesture();
            if (launchUserSwitcher) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_USER_SWITCHER_DOUBLE_TAP_POWER);
            }
        } else if (launchAudioRecord) {
            Slog.i(TAG, "Power button double tap gesture detected, toggling the audio recording."
                    + " Interval=" + powerTapInterval + "ms");
            launchAudioRecord = handleAudioRecordGesture();
            if (launchAudioRecord) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_AUDIO_RECORD_DOUBLE_TAP_POWER);
            }
        } else if (launchShutdown) {
            Slog.i(TAG, "Power button double tap gesture detected, asking to shut down."
                    + " Interval=" + powerTapInterval + "ms");
            launchShutdown = handleShutdownGesture();
            if (launchShutdown) {
                mUiEventLogger.log(GestureLauncherEvent.GESTURE_SHUTDOWN_DOUBLE_TAP_POWER);
            }
        } else if (launchEmergencyGesture) {
            Slog.i(TAG, "Emergency gesture detected, launching.");
            launchEmergencyGesture = handleEmergencyGesture();
            mUiEventLogger.log(GestureLauncherEvent.GESTURE_EMERGENCY_TAP_POWER);
            // Record emergency trigger time if emergency UI was launched
            if (launchEmergencyGesture) {
                synchronized (this) {
                    mLastEmergencyGestureTriggered = event.getEventTime();
                }
            }
        }
        mMetricsLogger.histogram("power_consecutive_short_tap_count",
                mPowerButtonSlowConsecutiveTaps);
        mMetricsLogger.histogram("power_double_tap_interval", (int) powerTapInterval);

        outLaunched.value = launchCamera || launchEmergencyGesture || launchWallet
                || launchFlashlight || launchLockdown || launchUserSwitcher
                || launchAudioRecord || launchShutdown;
        // Intercept power key event if the press is part of a gesture (camera, eGesture) and the
        // user has completed setup.
        return intercept && isUserSetupComplete();
    }

    /**
     * Fetches and sends gestureTargetActivityPendingIntent from QuickAccessWallet, which is a
     * specific activity that QuickAccessWalletService has defined to be launch on detection of the
     * power button gesture.
     */
    private boolean sendGestureTargetActivityPendingIntent() {
        boolean userSetupComplete = isUserSetupComplete();
        if (mQuickAccessWalletClient == null
                || !mQuickAccessWalletClient.isWalletServiceAvailable()) {
            Slog.w(TAG, "QuickAccessWalletService is not available, ignoring wallet gesture.");
            return false;
        }

        if (!userSetupComplete) {
            if (DBG) {
                Slog.d(TAG, "userSetupComplete = false, ignoring wallet gesture.");
            }
            return false;
        }
        if (DBG) {
            Slog.d(TAG, "userSetupComplete = true, performing wallet gesture.");
        }

        mQuickAccessWalletClient.getGestureTargetActivityPendingIntent(
                getContext().getMainExecutor(),
                gesturePendingIntent -> {
                    if (gesturePendingIntent == null) {
                        Slog.d(TAG, "getGestureTargetActivityPendingIntent is null.");
                        sendFallbackPendingIntent();
                        return;
                    }
                    sendPendingIntentWithBackgroundStartPrivileges(gesturePendingIntent);
                });
        return true;
    }

    /**
     * If gestureTargetActivityPendingIntent is null, this method is invoked to start the activity
     * that QuickAccessWalletService has defined to host the Wallet view, which is typically the
     * home screen of the Wallet application.
     */
    private void sendFallbackPendingIntent() {
        mQuickAccessWalletClient.getWalletPendingIntent(
                getContext().getMainExecutor(),
                walletPendingIntent -> {
                    if (walletPendingIntent == null) {
                        Slog.w(TAG, "getWalletPendingIntent returns null. Not launching "
                                + "anything for wallet.");
                        return;
                    }
                    sendPendingIntentWithBackgroundStartPrivileges(walletPendingIntent);
                });
    }

    private void sendPendingIntentWithBackgroundStartPrivileges(PendingIntent pendingIntent) {
        try {
            pendingIntent.send(GRANT_BACKGROUND_START_PRIVILEGES);
        } catch (PendingIntent.CanceledException e) {
            Slog.e(TAG, "PendingIntent was canceled", e);
        }
    }

    /**
     * @return true if camera was launched, false otherwise.
     */
    @VisibleForTesting
    boolean handleCameraGesture(boolean useWakelock, int source) {
        Trace.traceBegin(Trace.TRACE_TAG_ACTIVITY_MANAGER, "GestureLauncher:handleCameraGesture");
        try {
            if (!ExtSettings.ALLOW_KEYGUARD_CAMERA.get(mContext)) {
                if (mContext.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                    return false;
                }
            }
            boolean userSetupComplete = isUserSetupComplete();
            if (!userSetupComplete) {
                if (DBG) {
                    Slog.d(TAG, String.format(
                            "userSetupComplete = %s, ignoring camera gesture.",
                            userSetupComplete));
                }
                return false;
            }
            if (DBG) {
                Slog.d(TAG, String.format(
                        "userSetupComplete = %s, performing camera gesture.",
                        userSetupComplete));
            }

            if (useWakelock) {
                // Make sure we don't sleep too early
                mWakeLock.acquire(500L);
            }
            StatusBarManagerInternal service = LocalServices.getService(
                    StatusBarManagerInternal.class);
            service.onCameraLaunchGestureDetected(source);
            return true;
        } finally {
            Trace.traceEnd(Trace.TRACE_TAG_ACTIVITY_MANAGER);
        }
    }

    @VisibleForTesting
    boolean handleWalletGesture() {
        Trace.traceBegin(Trace.TRACE_TAG_ACTIVITY_MANAGER,
                "GestureLauncher:handleWalletGesture");
        try {
            boolean userSetupComplete = isUserSetupComplete();
            if (!userSetupComplete) {
                if (DBG) {
                    Slog.d(TAG, "userSetupComplete = false, ignoring wallet gesture.");
                }
                return false;
            }
            if (DBG) {
                Slog.d(TAG, "userSetupComplete = true, performing wallet gesture.");
            }

            StatusBarManagerInternal service = LocalServices.getService(
                    StatusBarManagerInternal.class);
            service.onWalletLaunchGestureDetected();
            return true;
        } finally {
            Trace.traceEnd(Trace.TRACE_TAG_ACTIVITY_MANAGER);
        }
    }

    @VisibleForTesting
    boolean handleFlashlightGesture() {
        Trace.traceBegin(Trace.TRACE_TAG_ACTIVITY_MANAGER,
                "GestureLauncher:handleFlashlightGesture");
        try {
            boolean userSetupComplete = isUserSetupComplete();
            if (!userSetupComplete) {
                if (DBG) {
                    Slog.d(TAG, "userSetupComplete = false, ignoring flashlight gesture.");
                }
                return false;
            }
            if (DBG) {
                Slog.d(TAG, "userSetupComplete = true, performing flashlight gesture.");
            }

            StatusBarManagerInternal service = LocalServices.getService(
                    StatusBarManagerInternal.class);
            service.onFlashlightGestureDetected();
            return true;
        } finally {
            Trace.traceEnd(Trace.TRACE_TAG_ACTIVITY_MANAGER);
        }
    }

    @VisibleForTesting
    boolean handleAudioRecordGesture() {
        if (!isUserSetupComplete()) {
            return false;
        }
        // SystemUI runs as the system user and records the audio in a foreground service.
        mContext.sendBroadcastAsUser(
                new Intent(ACTION_TOGGLE_AUDIO_RECORDING)
                        .setPackage("com.android.systemui")
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                UserHandle.SYSTEM);
        return true;
    }

    /** Shows the system's shutdown confirmation: nothing is turned off without it. */
    @VisibleForTesting
    boolean handleShutdownGesture() {
        if (!isUserSetupComplete()) {
            return false;
        }
        // Like the profile selector, it is shown after the screen is on again: the first press
        // of the double press turns the screen off.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() ->
                mContext.startActivityAsUser(
                        new Intent(Intent.ACTION_REQUEST_SHUTDOWN)
                                .putExtra(Intent.EXTRA_KEY_CONFIRM, true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        UserHandle.CURRENT), USER_SWITCHER_DIALOG_DELAY_MS);
        return true;
    }

    /** The user that was active before a double press switched to the chosen one. */
    private int mUserBeforeQuickSwitch = UserHandle.USER_NULL;

    /**
     * Switches straight to the user chosen in Settings ({@link ExtSettings#POWER_DOUBLE_PRESS_USER}),
     * and back to the previous user when pressed while that user is active. Returns false when no
     * user is chosen or it can't be switched to, so the profile selector is shown instead.
     */
    private boolean quickSwitchUser() {
        final int target = ExtSettings.POWER_DOUBLE_PRESS_USER.get(mContext);
        if (target < 0) {
            return false;
        }
        final UserManager um = mContext.getSystemService(UserManager.class);
        if (um == null || um.hasUserRestriction(UserManager.DISALLOW_USER_SWITCH)) {
            return false;
        }
        final android.content.pm.UserInfo targetInfo = um.getUserInfo(target);
        if (targetInfo == null || !targetInfo.isFull()) {
            return false;
        }
        final int current = android.app.ActivityManager.getCurrentUser();
        int to;
        if (current != target) {
            mUserBeforeQuickSwitch = current;
            to = target;
        } else {
            to = UserHandle.USER_NULL;
            final android.content.pm.UserInfo before = mUserBeforeQuickSwitch == UserHandle.USER_NULL
                    ? null : um.getUserInfo(mUserBeforeQuickSwitch);
            if (before != null && before.isFull() && before.id != current) {
                to = before.id;
            } else {
                // After a reboot nothing is remembered: go to the first other user.
                for (android.content.pm.UserInfo u : um.getAliveUsers()) {
                    if (u.isFull() && u.id != current && (to == UserHandle.USER_NULL
                            || u.id < to)) {
                        to = u.id;
                    }
                }
            }
            if (to == UserHandle.USER_NULL) {
                return false;
            }
        }
        final int switchTo = to;
        BackgroundThread.getHandler().post(() -> {
            try {
                android.app.ActivityManager.getService().switchUser(switchTo);
            } catch (RemoteException e) {
                Slog.e(TAG, "Couldn't switch to user " + switchTo, e);
            }
        });
        return true;
    }

    @VisibleForTesting
    boolean handleUserSwitcherGesture() {
        if (!isUserSetupComplete()) {
            return false;
        }
        if (quickSwitchUser()) {
            return true;
        }
        // SystemUI runs as the system user and shows its profile selector dialog. The first press
        // of the double press turns the screen off and the second one wakes it up again, and a
        // dialog that is shown during that closes itself when it sees the screen turning off.
        // So the dialog is requested after the screen is on again.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() ->
                mContext.sendBroadcastAsUser(
                        new Intent(ACTION_LAUNCH_USER_SWITCHER_DIALOG)
                                .setPackage("com.android.systemui")
                                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                        UserHandle.SYSTEM), USER_SWITCHER_DIALOG_DELAY_MS);
        return true;
    }

    @VisibleForTesting
    boolean handleLockdownGesture() {
        Trace.traceBegin(Trace.TRACE_TAG_ACTIVITY_MANAGER,
                "GestureLauncher:handleLockdownGesture");
        try {
            boolean userSetupComplete = isUserSetupComplete();
            if (!userSetupComplete) {
                if (DBG) {
                    Slog.d(TAG, "userSetupComplete = false, ignoring lockdown gesture.");
                }
                return false;
            }
            if (DBG) {
                Slog.d(TAG, "userSetupComplete = true, performing lockdown gesture.");
            }

            // Toggles lockdown mode. It does not lock the device or change how it unlocks.
            BackgroundThread.getHandler().post(this::toggleLockdownMode);
            return true;
        } finally {
            Trace.traceEnd(Trace.TRACE_TAG_ACTIVITY_MANAGER);
        }
    }

    /**
     * Per-user record of lockdown mode: {@link #LOCKDOWN_STATE_ACTIVE} plus one bit per item
     * lockdown turned off or blocked (Settings.Secure.LOCKDOWN_ACTION_* bits, NFC separate),
     * so turning lockdown off restores only what it changed. Kept in Settings so it survives
     * a reboot. 0 = lockdown mode is off.
     */
    private static final String LOCKDOWN_STATE_SETTING = "double_tap_power_lockdown_state";
    /** Sent by SystemUI (the Quick Settings tile); see LockdownModeState in SystemUI. */
    private static final String ACTION_TOGGLE_LOCKDOWN_MODE =
            "com.android.server.action.TOGGLE_LOCKDOWN_MODE";
    private static final int LOCKDOWN_STATE_ACTIVE = 1 << 16;
    private static final int LOCKDOWN_STATE_NFC = 1 << 8;
    private static final int LOCKDOWN_STATE_SENSORS = Settings.Secure.LOCKDOWN_ACTION_MICROPHONE
            | Settings.Secure.LOCKDOWN_ACTION_CAMERA;

    /** One thing lockdown can turn off and later turn back on. */
    private static final class LockdownItem {
        final int actionFlag;   // Settings.Secure.LOCKDOWN_ACTION_* that selects it
        final int stateBit;     // bit recorded in LOCKDOWN_STATE_SETTING when changed
        final String name;
        final java.util.function.BooleanSupplier isOn;   // on / not blocked right now
        final Runnable turnOff;
        final Runnable restore;

        LockdownItem(int actionFlag, int stateBit, String name,
                java.util.function.BooleanSupplier isOn, Runnable turnOff, Runnable restore) {
            this.actionFlag = actionFlag;
            this.stateBit = stateBit;
            this.name = name;
            this.isOn = isOn;
            this.turnOff = turnOff;
            this.restore = restore;
        }
    }

    /**
     * In application order: airplane mode first (it turns Wi-Fi and Bluetooth off itself, so
     * their "was on" state is read before anything changes); restored in reverse order.
     */
    private List<LockdownItem> lockdownItems() {
        final Context btContext = mContext.createAttributionContext("lockdown");
        final ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
        final WifiManager wifi = mContext.getSystemService(WifiManager.class);
        final TetheringManager tethering = mContext.getSystemService(TetheringManager.class);
        final TelephonyManager telephony = mContext.getSystemService(TelephonyManager.class);
        final SensorPrivacyManagerInternal spm =
                LocalServices.getService(SensorPrivacyManagerInternal.class);
        final List<LockdownItem> items = new ArrayList<>();
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_AIRPLANE_MODE,
                Settings.Secure.LOCKDOWN_ACTION_AIRPLANE_MODE, "airplane mode",
                () -> Settings.Global.getInt(mContext.getContentResolver(),
                        Settings.Global.AIRPLANE_MODE_ON, 0) == 0,
                () -> cm.setAirplaneMode(true),
                () -> cm.setAirplaneMode(false)));
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_HOTSPOT,
                Settings.Secure.LOCKDOWN_ACTION_HOTSPOT, "hotspot",
                wifi::isWifiApEnabled,
                () -> tethering.stopTethering(TetheringManager.TETHERING_WIFI),
                () -> tethering.startTethering(new TetheringManager.TetheringRequest.Builder(
                                TetheringManager.TETHERING_WIFI)
                                .setShouldShowEntitlementUi(false).build(),
                        Runnable::run, new TetheringManager.StartTetheringCallback() {})));
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_WIFI,
                Settings.Secure.LOCKDOWN_ACTION_WIFI, "wifi",
                wifi::isWifiEnabled,
                () -> wifi.setWifiEnabled(false),
                () -> wifi.setWifiEnabled(true)));
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_BLUETOOTH,
                Settings.Secure.LOCKDOWN_ACTION_BLUETOOTH, "bluetooth",
                () -> {
                    BluetoothAdapter a = bluetooth(btContext);
                    return a != null && a.isEnabled();
                },
                // The Bluetooth service rejects system_server calls without an attribution tag.
                () -> bluetooth(btContext).disable(),
                () -> bluetooth(btContext).enable()));
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_RADIOS,
                Settings.Secure.LOCKDOWN_ACTION_RADIOS, "mobile radio",
                () -> telephony != null && !telephony.getRadioPowerOffReasons()
                        .contains(TelephonyManager.RADIO_POWER_REASON_USER),
                () -> telephony.requestRadioPowerOffForReason(
                        TelephonyManager.RADIO_POWER_REASON_USER),
                () -> telephony.clearRadioPowerOffForReason(
                        TelephonyManager.RADIO_POWER_REASON_USER)));
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_RADIOS,
                LOCKDOWN_STATE_NFC, "nfc",
                () -> {
                    NfcAdapter nfc = NfcAdapter.getDefaultAdapter(mContext);
                    return nfc != null && nfc.isEnabled();
                },
                () -> NfcAdapter.getDefaultAdapter(mContext).disable(),
                () -> NfcAdapter.getDefaultAdapter(mContext).enable()));
        final LocationManager location = mContext.getSystemService(LocationManager.class);
        final UserHandle user = UserHandle.of(mUserId);
        items.add(new LockdownItem(Settings.Secure.LOCKDOWN_ACTION_LOCATION,
                Settings.Secure.LOCKDOWN_ACTION_LOCATION, "location",
                () -> location.isLocationEnabledForUser(user),
                () -> location.setLocationEnabledForUser(false, user),
                () -> location.setLocationEnabledForUser(true, user)));
        for (int sensor : new int[] {SensorPrivacyManager.Sensors.MICROPHONE,
                SensorPrivacyManager.Sensors.CAMERA}) {
            int flag = sensor == SensorPrivacyManager.Sensors.MICROPHONE
                    ? Settings.Secure.LOCKDOWN_ACTION_MICROPHONE
                    : Settings.Secure.LOCKDOWN_ACTION_CAMERA;
            items.add(new LockdownItem(flag, flag,
                    sensor == SensorPrivacyManager.Sensors.MICROPHONE ? "microphone" : "camera",
                    () -> !spm.isSensorPrivacyEnabled(mUserId, sensor),
                    // Blocking works even while locked (it can only make things stricter).
                    () -> spm.blockSensorForLockdown(mUserId, sensor),
                    // Unblocking goes through the normal path, which refuses while locked.
                    () -> mContext.getSystemService(SensorPrivacyManager.class)
                            .setSensorPrivacyForProfileGroup(SensorPrivacyManager.Sources.OTHER,
                                    sensor, false, mUserId)));
        }
        return items;
    }

    private static BluetoothAdapter bluetooth(Context context) {
        return context.getSystemService(BluetoothManager.class).getAdapter();
    }

    /** Runs on BackgroundThread, so toggles never overlap. */
    private void toggleLockdownMode() {
        final ContentResolver cr = mContext.getContentResolver();
        final int state = Settings.Secure.getIntForUser(cr, LOCKDOWN_STATE_SETTING, 0, mUserId);
        final List<LockdownItem> items = lockdownItems();

        if ((state & LOCKDOWN_STATE_ACTIVE) == 0) {
            final int actions = Settings.Secure.getIntForUser(cr,
                    Settings.Secure.DOUBLE_TAP_POWER_LOCKDOWN_ACTIONS,
                    Settings.Secure.LOCKDOWN_ACTIONS_DEFAULT, mUserId);
            // Read every "was on" first: airplane mode changes Wi-Fi and Bluetooth.
            final boolean[] wasOn = new boolean[items.size()];
            for (int i = 0; i < items.size(); i++) {
                LockdownItem item = items.get(i);
                wasOn[i] = (actions & item.actionFlag) != 0
                        && runLockdownStep("check " + item.name, () -> item.isOn.getAsBoolean());
            }
            int changed = 0;
            for (int i = 0; i < items.size(); i++) {
                LockdownItem item = items.get(i);
                if (wasOn[i] && runLockdownStep(item.name + " off", () -> {
                    item.turnOff.run();
                    return true;
                })) {
                    changed |= item.stateBit;
                }
            }
            Settings.Secure.putIntForUser(cr, LOCKDOWN_STATE_SETTING,
                    LOCKDOWN_STATE_ACTIVE | changed, mUserId);
            Slog.i(TAG, "Lockdown mode on: actions=0x" + Integer.toHexString(actions)
                    + " changed=0x" + Integer.toHexString(changed));
            showLockdownToast(com.android.internal.R.string.lockdown_mode_on_toast);
            return;
        }

        // Turning off: restore in reverse order. Camera and microphone can't be unblocked
        // while the device is locked; they stay blocked and lockdown stays on for them.
        final boolean locked = mContext.getSystemService(KeyguardManager.class)
                .isDeviceLocked(mUserId);
        int remaining = 0;
        for (int i = items.size() - 1; i >= 0; i--) {
            LockdownItem item = items.get(i);
            if ((state & item.stateBit) == 0) continue;
            if (locked && (item.stateBit & LOCKDOWN_STATE_SENSORS) != 0) {
                remaining |= item.stateBit;
                continue;
            }
            runLockdownStep(item.name + " on", () -> {
                item.restore.run();
                return true;
            });
        }
        if (remaining != 0) {
            Settings.Secure.putIntForUser(cr, LOCKDOWN_STATE_SETTING,
                    LOCKDOWN_STATE_ACTIVE | remaining, mUserId);
            Slog.i(TAG, "Lockdown mode partly off; camera/mic stay blocked until unlocked");
            showLockdownToast(com.android.internal.R.string.lockdown_mode_off_locked_toast);
        } else {
            Settings.Secure.putIntForUser(cr, LOCKDOWN_STATE_SETTING, 0, mUserId);
            Slog.i(TAG, "Lockdown mode off: restored=0x" + Integer.toHexString(state
                    & ~LOCKDOWN_STATE_ACTIVE));
            showLockdownToast(com.android.internal.R.string.lockdown_mode_off_toast);
        }
    }

    private void showLockdownToast(int resId) {
        UiThread.getHandler().post(() ->
                Toast.makeText(mContext, resId, Toast.LENGTH_SHORT).show());
    }

    /** Runs one lockdown step; a failure is logged, returns false, and does not stop others. */
    private static boolean runLockdownStep(String name,
            java.util.function.BooleanSupplier step) {
        try {
            return step.getAsBoolean();
        } catch (RuntimeException e) {
            Slog.w(TAG, "Lockdown step '" + name + "' failed", e);
            return false;
        }
    }

    /**
     * @return true if emergency gesture UI was launched, false otherwise.
     */
    @VisibleForTesting
    boolean handleEmergencyGesture() {
        Trace.traceBegin(Trace.TRACE_TAG_ACTIVITY_MANAGER,
                "GestureLauncher:handleEmergencyGesture");
        try {
            boolean userSetupComplete = isUserSetupComplete();
            if (!userSetupComplete) {
                if (DBG) {
                    Slog.d(TAG, String.format(
                            "userSetupComplete = %s, ignoring emergency gesture.",
                            userSetupComplete));
                }
                return false;
            }
            if (DBG) {
                Slog.d(TAG, String.format(
                        "userSetupComplete = %s, performing emergency gesture.",
                        userSetupComplete));
            }

            StatusBarManagerInternal service = LocalServices.getService(
                    StatusBarManagerInternal.class);
            service.onEmergencyActionLaunchGestureDetected();
            return true;
        } finally {
            Trace.traceEnd(Trace.TRACE_TAG_ACTIVITY_MANAGER);
        }
    }

    private boolean isUserSetupComplete() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.USER_SETUP_COMPLETE, 0, UserHandle.USER_CURRENT) != 0;
    }

    private final BroadcastReceiver mUserReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_SWITCHED.equals(intent.getAction())) {
                mUserId = intent.getIntExtra(Intent.EXTRA_USER_HANDLE, 0);
                mContext.getContentResolver().unregisterContentObserver(mSettingObserver);
                registerContentObservers();
                updateCameraRegistered();
                updateCameraDoubleTapPowerEnabled();
                if (launchWalletOptionOnPowerDoubleTap()) {
                    updateWalletDoubleTapPowerEnabled();
                    updateFlashlightDoubleTapPowerEnabled();
                    updateLockdownDoubleTapPowerEnabled();
                    updateUserSwitcherDoubleTapPowerEnabled();
                    updateAudioRecordDoubleTapPowerEnabled();
                    updateShutdownDoubleTapPowerEnabled();
                }
                updateEmergencyGestureEnabled();
                updateEmergencyGesturePowerButtonCooldownPeriodMs();
            }
        }
    };

    private final ContentObserver mSettingObserver = new ContentObserver(new Handler()) {
        public void onChange(boolean selfChange, Uri uri, int userId) {
            if (userId == mUserId) {
                updateCameraRegistered();
                updateCameraDoubleTapPowerEnabled();
                if (launchWalletOptionOnPowerDoubleTap()) {
                    updateWalletDoubleTapPowerEnabled();
                    updateFlashlightDoubleTapPowerEnabled();
                    updateLockdownDoubleTapPowerEnabled();
                    updateUserSwitcherDoubleTapPowerEnabled();
                    updateAudioRecordDoubleTapPowerEnabled();
                    updateShutdownDoubleTapPowerEnabled();
                }
                updateEmergencyGestureEnabled();
                updateEmergencyGesturePowerButtonCooldownPeriodMs();
            }
        }
    };

    private final class GestureEventListener implements SensorEventListener {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (!mCameraLaunchRegistered) {
              if (DBG) Slog.d(TAG, "Ignoring gesture event because it's unregistered.");
              return;
            }
            if (event.sensor == mCameraLaunchSensor) {
                if (DBG) {
                    float[] values = event.values;
                    Slog.d(TAG, String.format("Received a camera launch event: " +
                            "values=[%.4f, %.4f, %.4f].", values[0], values[1], values[2]));
                }
                if (handleCameraGesture(true /* useWakelock */,
                        StatusBarManager.CAMERA_LAUNCH_SOURCE_WIGGLE)) {
                    mMetricsLogger.action(MetricsEvent.ACTION_WIGGLE_CAMERA_GESTURE);
                    mUiEventLogger.log(GestureLauncherEvent.GESTURE_CAMERA_WIGGLE);
                    trackCameraLaunchEvent(event);
                }
                return;
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // Ignored.
        }

        private void trackCameraLaunchEvent(SensorEvent event) {
            long now = SystemClock.elapsedRealtime();
            long totalDuration = now - mCameraGestureOnTimeMs;
            // values[0]: ratio between total time duration when accel is turned on and time
            //            duration since camera launch gesture is subscribed.
            // values[1]: ratio between total time duration when gyro is turned on and time duration
            //            since camera launch gesture is subscribed.
            // values[2]: extra information
            float[] values = event.values;

            long sensor1OnTime = (long) (totalDuration * (double) values[0]);
            long sensor2OnTime = (long) (totalDuration * (double) values[1]);
            int extra = (int) values[2];

            // We only log the difference in the event log to make aggregation easier.
            long gestureOnTimeDiff = now - mCameraGestureLastEventTime;
            long sensor1OnTimeDiff = sensor1OnTime - mCameraGestureSensor1LastOnTimeMs;
            long sensor2OnTimeDiff = sensor2OnTime - mCameraGestureSensor2LastOnTimeMs;
            int extraDiff = extra - mCameraLaunchLastEventExtra;

            // Gating against negative time difference. This doesn't usually happen, but it may
            // happen because of numeric errors.
            if (gestureOnTimeDiff < 0 || sensor1OnTimeDiff < 0 || sensor2OnTimeDiff < 0) {
                if (DBG) Slog.d(TAG, "Skipped event logging because negative numbers.");
                return;
            }

            if (DBG) Slog.d(TAG, String.format("totalDuration: %d, sensor1OnTime: %s, " +
                    "sensor2OnTime: %d, extra: %d",
                    gestureOnTimeDiff,
                    sensor1OnTimeDiff,
                    sensor2OnTimeDiff,
                    extraDiff));
            EventLogTags.writeCameraGestureTriggered(
                    gestureOnTimeDiff,
                    sensor1OnTimeDiff,
                    sensor2OnTimeDiff,
                    extraDiff);

            mCameraGestureLastEventTime = now;
            mCameraGestureSensor1LastOnTimeMs = sensor1OnTime;
            mCameraGestureSensor2LastOnTimeMs = sensor2OnTime;
            mCameraLaunchLastEventExtra = extra;
        }
    }

    private final class CameraLiftTriggerEventListener extends TriggerEventListener {
        @Override
        public void onTrigger(TriggerEvent event) {
            if (DBG_CAMERA_LIFT) Slog.d(TAG, String.format("onTrigger event - time: %d, name: %s",
                    event.timestamp, event.sensor.getName()));
            if (!mCameraLiftRegistered) {
              if (DBG_CAMERA_LIFT) Slog.d(TAG, "Ignoring camera lift event because it's " +
                      "unregistered.");
              return;
            }
            if (event.sensor == mCameraLiftTriggerSensor) {
                Resources resources = mContext.getResources();
                SensorManager sensorManager = (SensorManager) mContext.getSystemService(
                        Context.SENSOR_SERVICE);
                boolean keyguardShowingAndNotOccluded =
                        mWindowManagerInternal.isKeyguardShowingAndNotOccluded();
                boolean interactive = mPowerManager.isInteractive();
                if (DBG_CAMERA_LIFT) {
                    float[] values = event.values;
                    Slog.d(TAG, String.format("Received a camera lift trigger " +
                            "event: values=[%.4f], keyguard showing: %b, interactive: %b", values[0],
                            keyguardShowingAndNotOccluded, interactive));
                }
                if (keyguardShowingAndNotOccluded || !interactive) {
                    if (handleCameraGesture(true /* useWakelock */,
                            StatusBarManager.CAMERA_LAUNCH_SOURCE_LIFT_TRIGGER)) {
                        MetricsLogger.action(mContext, MetricsEvent.ACTION_CAMERA_LIFT_TRIGGER);
                        mUiEventLogger.log(GestureLauncherEvent.GESTURE_CAMERA_LIFT);
                    }
                } else {
                    if (DBG_CAMERA_LIFT) Slog.d(TAG, "Ignoring lift event");
                }

                mCameraLiftRegistered = sensorManager.requestTriggerSensor(
                        mCameraLiftTriggerListener, mCameraLiftTriggerSensor);

                if (DBG_CAMERA_LIFT) Slog.d(TAG, "Camera lift trigger sensor re-registered: " +
                        mCameraLiftRegistered);
                return;
            }
        }
    }
}
