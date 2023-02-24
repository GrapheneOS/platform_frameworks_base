package android.ext.settings;

import android.annotation.Hide;
import android.provider.Settings;

@Hide
public class PinScramblingSettings {

    public static final BoolSetting PRIMARY_PIN = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.SCRAMBLE_PIN_LAYOUT_PRIMARY, false);

    public static final BoolSetting SIM_PIN = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.SCRAMBLE_SIM_PIN_LAYOUT,
            // inherit lockscreen PIN setting by default
            PRIMARY_PIN::get);

    public static final BoolSetting SECONDARY_PIN = new BoolSetting(
            Setting.Scope.PER_USER, Settings.Secure.SCRAMBLE_PIN_LAYOUT_SECONDARY, false);
}
