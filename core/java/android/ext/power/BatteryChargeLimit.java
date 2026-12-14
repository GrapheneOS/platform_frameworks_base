package android.ext.power;

import android.annotation.Hide;
import android.content.Context;
import android.ext.settings.BoolSetting;
import android.ext.settings.IntSetting;
import android.ext.settings.Setting;
import android.os.Build;
import android.provider.Settings;

@Hide
public class BatteryChargeLimit {
    public static final int CHARGE_LEVEL = 80;

    /** Charge all the way to 100%. */
    public static final int MODE_FULL = 0;
    /** Stop at {@link #CHARGE_LEVEL}. */
    public static final int MODE_LIMIT = 1;
    /** Hold at the limit and finish charging shortly before the first alarm (adaptive charging). */
    public static final int MODE_UNTIL_ALARM = 2;

    private static final BoolSetting SETTING = new BoolSetting(Setting.Scope.GLOBAL,
            Settings.Global.BATTERY_CHARGE_LIMIT, false);

    // Before the modes existed the on/off setting above chose between 80% and 100%.
    private static final IntSetting MODE_SETTING = new IntSetting(Setting.Scope.GLOBAL,
            Settings.Global.BATTERY_CHARGE_MODE,
            ctx -> SETTING.get(ctx) ? MODE_LIMIT : MODE_FULL,
            MODE_FULL, MODE_LIMIT, MODE_UNTIL_ALARM);

    private static final IntSetting SKIP_LEVEL_SETTING = new IntSetting(Setting.Scope.GLOBAL,
            Settings.Global.BATTERY_CHARGE_SKIP_LEVEL, 100, 80, 100);

    public static BoolSetting getSetting() {
        return SETTING;
    }

    public static IntSetting getModeSetting() {
        return MODE_SETTING;
    }

    public static IntSetting getSkipLevelSetting() {
        return SKIP_LEVEL_SETTING;
    }

    public static int getMode(Context context) {
        if (!isGoogleDevice()) {
            return MODE_FULL;
        }
        return MODE_SETTING.get(context);
    }

    /** True while the charger stops at {@link #CHARGE_LEVEL}. */
    public static boolean isChargeLimitEnabled(Context context) {
        return getMode(context) == MODE_LIMIT;
    }

    /** True when charging is held back in some way (the limit, or until the first alarm). */
    public static boolean isOptimizationEnabled(Context context) {
        return getMode(context) != MODE_FULL;
    }

    public static boolean isGoogleDevice() {
        return "Google".equals(Build.MANUFACTURER);
    }

    private BatteryChargeLimit() {}
}
