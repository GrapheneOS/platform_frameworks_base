package android.app.automation;

import android.annotation.Hide;

/**
 * String constants for every built-in trigger, condition and action type.
 */
@Hide
public final class AutomationTypes {
    private AutomationTypes() {}

    // ---- Triggers ----
    public static final String TRIGGER_SCREEN_STATE = "trigger.screen_state";
    public static final String TRIGGER_WIFI         = "trigger.wifi";
    public static final String TRIGGER_BLUETOOTH    = "trigger.bluetooth";
    public static final String TRIGGER_BATTERY      = "trigger.battery";
    public static final String TRIGGER_TIME         = "trigger.time";
    public static final String TRIGGER_PACKAGE      = "trigger.package";
    public static final String TRIGGER_LOCATION     = "trigger.location";
    public static final String TRIGGER_HEADSET      = "trigger.headset";
    public static final String TRIGGER_SCREEN_UNLOCK = "trigger.screen_unlock";
    public static final String TRIGGER_BOOT = "trigger.boot";
    public static final String TRIGGER_BATTERY_SAVER = "trigger.battery_saver";
    public static final String TRIGGER_DARK_MODE = "trigger.dark_mode";
    public static final String TRIGGER_RINGER_MODE = "trigger.ringer_mode";
    public static final String TRIGGER_VOLUME = "trigger.volume";
    public static final String TRIGGER_FLASHLIGHT = "trigger.flashlight";
    public static final String TRIGGER_BRIGHTNESS = "trigger.brightness";
    public static final String TRIGGER_MOBILE_DATA = "trigger.mobile_data";
    public static final String TRIGGER_WIFI_STATE = "trigger.wifi_state";
    public static final String TRIGGER_BLUETOOTH_STATE = "trigger.bluetooth_state";
    public static final String TRIGGER_AIRPLANE_MODE = "trigger.airplane_mode";
    public static final String TRIGGER_HOTSPOT = "trigger.hotspot";
    public static final String TRIGGER_CALL = "trigger.call";
    public static final String TRIGGER_SMS_RECEIVED = "trigger.sms_received";
    public static final String TRIGGER_SMS_SENT = "trigger.sms_sent";
    public static final String TRIGGER_APP_LAUNCH = "trigger.app_launch";
    public static final String TRIGGER_NOTIFICATION = "trigger.notification";
    public static final String TRIGGER_NETWORK_TYPE = "trigger.network_type";
    public static final String TRIGGER_WIFI_SIGNAL = "trigger.wifi_signal";
    public static final String TRIGGER_ALARM = "trigger.alarm";

    // ---- Conditions ----
    public static final String CONDITION_CHARGING       = "condition.charging";
    public static final String CONDITION_TIME_WINDOW    = "condition.time_window";
    public static final String CONDITION_WIFI           = "condition.wifi";
    public static final String CONDITION_FOREGROUND_APP = "condition.foreground_app";
    public static final String CONDITION_CALL_STATE     = "condition.call_state";
    public static final String CONDITION_BATTERY_LEVEL  = "condition.battery_level";
    public static final String CONDITION_AIRPLANE_MODE  = "condition.airplane_mode";
    public static final String CONDITION_SCREEN_ON = "condition.screen_on";
    public static final String CONDITION_DEVICE_LOCKED = "condition.device_locked";
    public static final String CONDITION_DARK_MODE = "condition.dark_mode";
    public static final String CONDITION_RINGER_MODE = "condition.ringer_mode";
    public static final String CONDITION_BATTERY_SAVER = "condition.battery_saver";
    public static final String CONDITION_BLUETOOTH_ON = "condition.bluetooth_on";
    public static final String CONDITION_WIFI_ON = "condition.wifi_on";
    public static final String CONDITION_MOBILE_DATA = "condition.mobile_data";
    public static final String CONDITION_HOTSPOT = "condition.hotspot";
    public static final String CONDITION_HEADSET = "condition.headset";
    public static final String CONDITION_DND = "condition.dnd";
    public static final String CONDITION_DAY_OF_WEEK = "condition.day_of_week";
    public static final String CONDITION_VOLUME_LEVEL = "condition.volume_level";
    public static final String CONDITION_AUTO_BRIGHTNESS = "condition.auto_brightness";

    // ---- Actions ----
    public static final String ACTION_WIFI        = "action.wifi";
    public static final String ACTION_DND         = "action.dnd";
    public static final String ACTION_LAUNCH_APP  = "action.launch_app";
    public static final String ACTION_BROADCAST   = "action.broadcast";
    public static final String ACTION_BRIGHTNESS  = "action.brightness";
    public static final String ACTION_VOLUME      = "action.volume";
    public static final String ACTION_RINGER_MODE = "action.ringer_mode";
    public static final String ACTION_SCREEN = "action.screen";
    public static final String ACTION_BATTERY_SAVER = "action.battery_saver";
    public static final String ACTION_DARK_MODE = "action.dark_mode";
    public static final String ACTION_FLASHLIGHT = "action.flashlight";
    public static final String ACTION_BRIGHTNESS_MODE = "action.brightness_mode";
    public static final String ACTION_MOBILE_DATA = "action.mobile_data";
    public static final String ACTION_BLUETOOTH = "action.bluetooth";
    public static final String ACTION_BLUETOOTH_DEVICE = "action.bluetooth_device";
    public static final String ACTION_WIFI_NETWORK = "action.wifi_network";
    public static final String ACTION_AIRPLANE_MODE = "action.airplane_mode";
    public static final String ACTION_HOTSPOT = "action.hotspot";
    public static final String ACTION_CALL = "action.call";
    public static final String ACTION_SEND_SMS = "action.send_sms";
    public static final String ACTION_NOTIFICATION = "action.notification";
    public static final String ACTION_VIBRATE = "action.vibrate";
    public static final String ACTION_SCREEN_TIMEOUT = "action.screen_timeout";
    public static final String ACTION_AUTO_ROTATE = "action.auto_rotate";
    public static final String ACTION_LOCATION = "action.location";
    public static final String ACTION_MEDIA = "action.media";

    // ---- Extras injected by the service into action params ----
    public static final String EXTRA_OWNER_UID     = "_ownerUid";
    public static final String EXTRA_OWNER_PACKAGE = "_ownerPackage";
    public static final String EXTRA_RULE_ID       = "_ruleId";
}
