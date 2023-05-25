package android.ext.settings;

import android.annotation.Hide;
import android.annotation.SystemApi;
import android.compat.annotation.UnsupportedAppUsage;
import android.os.SystemProperties;

@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
public class ConnChecksSetting {

    public static final int VAL_GRAPHENEOS = 0;
    public static final int VAL_STANDARD = 1;
    public static final int VAL_DISABLED = 2;
    public static final int VAL_DEFAULT = VAL_GRAPHENEOS;

    /**
     * Note that the underlying system property is read directly in packages/modules/DnsResolver
     * */
    @Hide
    public static final IntSysProperty SYS_PROP = new IntSysProperty(
            "persist.sys.connectivity_checks",
            ConnChecksSetting.VAL_DEFAULT,
            ConnChecksSetting.VAL_GRAPHENEOS, ConnChecksSetting.VAL_STANDARD, ConnChecksSetting.VAL_DISABLED
    );

    @UnsupportedAppUsage
    public static int get() {
        return SYS_PROP.get();
    }

    public static boolean put(int val) {
        return SYS_PROP.put(val);
    }

    /**
     * Use only during migration, to decide whether to perform it.
     */
    @Hide
    public static boolean isSet() {
        return !SystemProperties.get(SYS_PROP.getKey()).isEmpty();
    }

    private ConnChecksSetting() {}
}
