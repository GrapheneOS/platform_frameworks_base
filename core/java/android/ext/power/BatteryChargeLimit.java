package android.ext.power;

import android.annotation.Hide;
import android.content.Context;
import android.content.res.Resources;
import android.ext.settings.BoolSetting;
import android.ext.settings.Setting;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;

import com.android.internal.R;

@Hide
public class BatteryChargeLimit {
    public static final int CHARGE_LEVEL = 80;

    private static final BoolSetting SETTING = new BoolSetting(Setting.Scope.GLOBAL,
            Settings.Global.BATTERY_CHARGE_LIMIT, false);

    public static BoolSetting getSetting() {
        return SETTING;
    }

    public static boolean isChargeLimitEnabled(Context context) {
        if (isMotorolaDevice()) {
            // BatteryService restores the saved preference asynchronously. Only the applied
            // policy determines whether to suppress time-to-full estimates.
            return context.getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGING_POLICY)
                    == BatteryManager.CHARGING_POLICY_ADAPTIVE_LONGLIFE;
        }
        return isGoogleDevice() && SETTING.get(context);
    }

    public static boolean isSupported() {
        return isGoogleDevice() || isMotorolaDevice();
    }

    public static boolean isMotorolaDevice() {
        return Resources.getSystem().getBoolean(R.bool.config_use_moto_charge_limit);
    }

    public static boolean isGoogleDevice() {
        return "Google".equals(Build.MANUFACTURER);
    }

    private BatteryChargeLimit() {}
}
