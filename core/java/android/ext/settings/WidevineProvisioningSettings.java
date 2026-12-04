package android.ext.settings;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.content.Context;

import static android.annotation.SystemApi.Client.MODULE_LIBRARIES;

@SystemApi(client = MODULE_LIBRARIES)
public class WidevineProvisioningSettings {
    @Hide public static final int WV_GRAPHENEOS_PROXY = 0;
    @Hide public static final int WV_STANDARD_SERVER = 1;

    private static final String WV_GRAPHENEOS_PROXY_HOSTNAME = "widevineprovisioning.grapheneos.org";

    @Hide public static final IntSysProperty SERVER_SETTING = new IntSysProperty(
            "persist.sys.widevine_provisioning_server", WV_GRAPHENEOS_PROXY,
            WV_GRAPHENEOS_PROXY, WV_STANDARD_SERVER
    );

    @Nullable
    public static String getServerHostnameOverride(@NonNull Context ctx) {
        if (SERVER_SETTING.get() == WV_GRAPHENEOS_PROXY) {
            return WV_GRAPHENEOS_PROXY_HOSTNAME;
        }
        return null;
    }

    private WidevineProvisioningSettings() {}
}
