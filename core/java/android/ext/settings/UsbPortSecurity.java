package android.ext.settings;

import android.annotation.Hide;
import android.os.Build;
import android.provider.Settings;

@Hide
public class UsbPortSecurity {
    public static final int MODE_ALL_PORTS_DISABLED = 0;
    public static final int MODE_CHARGING_ONLY = 1;
    // doesn't apply to connections that were made before locking
    public static final int MODE_CHARGING_ONLY_WHEN_LOCKED = 2;
    // doesn't apply to connections that were made before locking or first unlock
    public static final int MODE_CHARGING_ONLY_WHEN_LOCKED_AFU = 3;
    public static final int MODE_ALL_PORTS_ENABLED = 4;

    // keep in sync with USB HAL implementations that check this sysprop during init
    public static final IntSysProperty MODE_SETTING = new IntSysProperty(
            "persist.security.usb_mode",
            // USB adb access is needed for debugging early boot failures
            Build.IS_DEBUGGABLE ? MODE_ALL_PORTS_ENABLED : MODE_CHARGING_ONLY_WHEN_LOCKED);

    // When the port is switched to MODE_ALL_PORTS_ENABLED, switch it back to the previous mode
    // after this many milliseconds. 0 means never.
    public static final IntSetting AUTO_REVERT_TIMEOUT = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.USBC_PORT_AUTO_REVERT, 0);
}
