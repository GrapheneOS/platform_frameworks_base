package android.ext.settings;

import android.annotation.BoolRes;
import android.annotation.Hide;
import android.annotation.IntegerRes;
import android.annotation.StringRes;
import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;

import com.android.internal.R;

import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Note that android.provider.Settings setting names should be defined in the corresponding classes,
 * since the readability of settings is determined by using Java reflection on members of that class.
 *
 * @see android.provider.Settings#getPublicSettingsForClass
 */
@Hide
public class ExtSettings {

    public static final BoolSysProperty EXEC_SPAWNING = new BoolSysProperty(
            "persist.security.exec_spawn", true);

    public static final BoolSetting ALLOW_KEYGUARD_CAMERA = new BoolSetting(
            Setting.Scope.SYSTEM_PROPERTY, "persist.keyguard.camera", true);

    public static final BoolSetting AUTO_GRANT_OTHER_SENSORS_PERMISSION = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.AUTO_GRANT_OTHER_SENSORS_PERMISSION, true);

    public static final IntSetting AUTO_REBOOT_TIMEOUT = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.AUTO_REBOOT_TIMEOUT,
            // default value: 18 hours
            (int) TimeUnit.HOURS.toMillis(18));

    public static final BoolSetting SCREENSHOT_TIMESTAMP_EXIF = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.SCREENSHOT_TIMESTAMP_EXIF, false);

    public static final BoolSysProperty ALLOW_GOOGLE_APPS_SPECIAL_ACCESS_TO_ACCELERATORS = new BoolSysProperty(
            // also accessed in native code, in frameworks/native/cmds/servicemanager/Access.cpp
            "persist.sys.allow_google_apps_special_access_to_accelerators", true);

    public static final BoolSetting BLOCK_PLAY_INTEGRITY_API_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.BLOCK_PLAY_INTEGRITY_API_BY_DEFAULT, false);

    public static final BoolSetting HIDE_OTHER_APPS_INSTALL_DETAILS = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.HIDE_OTHER_APPS_INSTALL_DETAILS, false);

    public static final IntSetting POWER_DOUBLE_PRESS_USER = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.POWER_DOUBLE_PRESS_USER, -1);

    public static final BoolSetting FORCE_COARSE_LOCATION_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.FORCE_COARSE_LOCATION_BY_DEFAULT, false);

    public static final BoolSetting SPOOF_BATTERY_STATE_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SPOOF_BATTERY_STATE_BY_DEFAULT, false);

    public static final BoolSetting USE_UTC_TIME_ZONE_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.USE_UTC_TIME_ZONE_BY_DEFAULT, false);

    public static final BoolSetting OTHER_SENSORS_OFF = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.OTHER_SENSORS_OFF, false);

    // GraphiumOS System Cloner
    public static final IntSetting SYSTEM_CLONE_USER_ID = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_USER_ID, UserHandle.USER_NULL);

    public static final BoolSetting SYSTEM_CLONE_HIDE_ENTRY = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_HIDE_ENTRY, false);

    public static final StringSetting SYSTEM_CLONE_SECRET_CODE = new StringSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_SECRET_CODE, "25663");

    public static final BoolSetting SYSTEM_CLONE_STOP_ON_EXIT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_STOP_ON_EXIT, false);

    public static final BoolSetting SYSTEM_CLONE_BRIDGE_NOTIFICATIONS = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_BRIDGE_NOTIFICATIONS, false);

    public static final BoolSetting SYSTEM_CLONE_ALLOW_CALLS_SMS = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_ALLOW_CALLS_SMS, true);

    public static final BoolSetting SYSTEM_CLONE_SHOW_QS_TILE = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_SHOW_QS_TILE, false);

    public static final IntSetting SYSTEM_CLONE_FINGER_ID = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_FINGER_ID, 0);

    public static final IntSetting SYSTEM_CLONE_RETURN_FINGER_ID = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.SYSTEM_CLONE_RETURN_FINGER_ID, 0);

    // Packages hidden from the launcher and from other apps: "package;package"
    public static final StringSetting HIDDEN_APPS = new StringSetting(
            Setting.Scope.PER_USER, Settings.Secure.HIDDEN_APPS, "");

    public static final BoolSetting THREE_FINGER_SCREENSHOT = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.THREE_FINGER_SCREENSHOT, false);

    public static final IntSetting SHAKE_GESTURE_ACTION = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.SHAKE_GESTURE_ACTION, 0);

    public static final IntSetting SHAKE_GESTURE_SENSITIVITY = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.SHAKE_GESTURE_SENSITIVITY, 5);

    public static final IntSetting BACK_TAP_SINGLE_ACTION = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.BACK_TAP_SINGLE_ACTION, 0);

    public static final IntSetting BACK_TAP_DOUBLE_ACTION = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.BACK_TAP_DOUBLE_ACTION, 0);

    public static final IntSetting BACK_TAP_SENSITIVITY = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.BACK_TAP_SENSITIVITY, 5);

    public static final BoolSetting VOLUME_KEY_MUSIC_CONTROL = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.VOLUME_KEY_MUSIC_CONTROL, false);

    // Time zone of each app that has the per-app time zone switch on: "package=zoneId;..."
    public static final StringSetting APP_TIME_ZONES = new StringSetting(
            Setting.Scope.PER_USER, Settings.Secure.APP_TIME_ZONES, "");

    public static final BoolSetting PRIVACY_INDICATOR_SENSORS = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.PRIVACY_INDICATOR_SENSORS, true);

    // GraphiumOS Dynamic Island: master switch (on by default) and one switch per source
    public static final BoolSetting DYNAMIC_ISLAND_ENABLED = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_ENABLED, true);

    public static final BoolSetting DYNAMIC_ISLAND_CALLS = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_CALLS, true);

    public static final BoolSetting DYNAMIC_ISLAND_MEDIA = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_MEDIA, true);

    public static final BoolSetting DYNAMIC_ISLAND_TIMER_ALARM = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_TIMER_ALARM, true);

    public static final BoolSetting DYNAMIC_ISLAND_CHARGING = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_CHARGING, true);

    public static final BoolSetting DYNAMIC_ISLAND_PRIVACY_RECORDING = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_PRIVACY_RECORDING, true);

    public static final BoolSetting DYNAMIC_ISLAND_NOTIFICATIONS = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_NOTIFICATIONS, true);

    public static final BoolSetting DYNAMIC_ISLAND_CONNECTIVITY = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_CONNECTIVITY, true);

    public static final BoolSetting DYNAMIC_ISLAND_HOTSPOT = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_HOTSPOT, true);

    public static final BoolSetting DYNAMIC_ISLAND_VPN = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_VPN, true);

    public static final BoolSetting DYNAMIC_ISLAND_BLUETOOTH = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_BLUETOOTH, true);

    public static final BoolSetting DYNAMIC_ISLAND_WIFI = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_WIFI, true);

    public static final BoolSetting DYNAMIC_ISLAND_FLASHLIGHT = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_FLASHLIGHT, true);

    public static final BoolSetting DYNAMIC_ISLAND_DND = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_DND, true);

    public static final BoolSetting DYNAMIC_ISLAND_LOW_BATTERY = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_LOW_BATTERY, true);

    public static final BoolSetting DYNAMIC_ISLAND_RINGER = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_RINGER, true);

    public static final BoolSetting DYNAMIC_ISLAND_AIRPLANE = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_AIRPLANE, true);

    public static final BoolSetting DYNAMIC_ISLAND_BATTERY_SAVER = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_BATTERY_SAVER, true);

    public static final BoolSetting DYNAMIC_ISLAND_NFC = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_NFC, true);

    public static final BoolSetting DYNAMIC_ISLAND_RECORDER = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_RECORDER, true);

    public static final BoolSetting DYNAMIC_ISLAND_UPDATES = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_UPDATES, true);

    public static final BoolSetting DYNAMIC_ISLAND_AUTOMATION = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_AUTOMATION, true);

    public static final BoolSetting DYNAMIC_ISLAND_FIREWALL = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_FIREWALL, true);

    // GraphiumOS Dynamic Island appearance
    public static final IntSetting DYNAMIC_ISLAND_ANIMATION = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_ANIMATION, 70);

    public static final IntSetting DYNAMIC_ISLAND_WIDTH = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_WIDTH, 100);

    public static final IntSetting DYNAMIC_ISLAND_HEIGHT = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_HEIGHT, 100);

    public static final IntSetting DYNAMIC_ISLAND_OFFSET_X = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_OFFSET_X, 0);

    public static final IntSetting DYNAMIC_ISLAND_OFFSET_Y = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_OFFSET_Y, 0);

    public static final IntSetting DYNAMIC_ISLAND_PREVIEW = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_PREVIEW, 0);

    public static final IntSetting DYNAMIC_ISLAND_TRANSIENT_SEC = new IntSetting(
            Setting.Scope.PER_USER, Settings.Secure.DYNAMIC_ISLAND_TRANSIENT_SEC, 4);

    // The amount of time in milliseconds before a disconnected Wi-Fi adapter is turned off
    public static final IntSetting WIFI_AUTO_OFF = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.WIFI_AUTO_OFF, 0 /* off by default */);

    // The amount of time in milliseconds before a disconnected Bluetooth adapter is turned off
    public static final IntSetting BLUETOOTH_AUTO_OFF = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.BLUETOOTH_AUTO_OFF, 0 /* off by default */);

    public static final BoolSysProperty ALLOW_NATIVE_DEBUG_BY_DEFAULT = new BoolSysProperty(
            "persist.native_debug", defaultBool(R.bool.setting_default_allow_native_debugging));

    // AppCompatConfig specifies which hardening features are compatible/incompatible with a
    // specific app.
    // This setting controls whether incompatible hardening features would be disabled by default
    // for that app. In both cases, user will still be able to enable/disable them manually.
    //
    // Note that hardening features that are marked as compatible are enabled unconditionally by
    // default, regardless of this setting.
    public static final BoolSetting ALLOW_DISABLING_HARDENING_VIA_APP_COMPAT_CONFIG = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.ALLOW_DISABLING_HARDENING_VIA_APP_COMPAT_CONFIG,
            defaultBool(R.bool.setting_default_allow_disabling_hardening_via_app_compat_config));

    public static final BoolSetting RESTRICT_MEMORY_DYN_CODE_LOADING_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.RESTRICT_MEMORY_DYN_CODE_LOADING_BY_DEFAULT,
            defaultBool(R.bool.setting_default_restrict_memory_dyn_code_loading));

    public static final BoolSetting RESTRICT_STORAGE_DYN_CODE_LOADING_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.RESTRICT_STORAGE_DYN_CODE_LOADING_BY_DEFAULT,
            defaultBool(R.bool.setting_default_restrict_storage_dyn_code_loading));

    public static final BoolSetting RESTRICT_WEBVIEW_DYN_CODE_LOADING_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.RESTRICT_WEBVIEW_DYN_CODE_LOADING_BY_DEFAULT,
            defaultBool(R.bool.setting_default_restrict_webview_dyn_code_loading));

    public static final BoolSetting FORCE_APP_MEMTAG_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.FORCE_APP_MEMTAG_BY_DEFAULT,
            defaultBool(R.bool.setting_default_force_app_memtag));

    public static final BoolSetting SHOW_SYSTEM_PROCESS_CRASH_NOTIFICATIONS = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.SHOW_SYSTEM_PROCESS_CRASH_NOTIFICATIONS, false);

    public static final BoolSetting DISALLOW_DELAYED_LOCKING_ON_USER_STOP = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.DISALLOW_DELAYED_LOCKING_ON_USER_STOP, false);

    public static final BoolSetting ALLOW_CLIPBOARD_READ_BY_DEFAULT = new BoolSetting(
            Setting.Scope.GLOBAL, Settings.Global.ALLOW_CLIPBOARD_READ_BY_DEFAULT,
            defaultBool(R.bool.setting_default_allow_clipboard_read));

    private ExtSettings() {}

    public static Function<Context, Boolean> defaultBool(@BoolRes int res) {
        return ctx -> ctx.getResources().getBoolean(res);
    }

    public static ToIntFunction<Context> defaultInt(@IntegerRes int res) {
        return ctx -> ctx.getResources().getInteger(res);
    }

    public static Function<Context, String> defaultString(@StringRes int res) {
        return ctx -> ctx.getString(res);
    }
}
