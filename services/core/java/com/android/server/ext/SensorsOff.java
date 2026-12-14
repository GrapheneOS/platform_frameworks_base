package com.android.server.ext;

import android.ext.settings.ExtSettings;
import android.os.SystemProperties;
import android.util.Slog;

/**
 * Mirrors Settings.Global.OTHER_SENSORS_OFF into a system property that SensorService (native
 * code in system_server) reads. See SensorService::isOtherSensorsOff().
 */
class SensorsOff {
    private static final String TAG = "SensorsOff";
    static final String PROPERTY = "sys.graphium.other_sensors_off";

    static void init(SystemServerExt sse) {
        update(sse);
        ExtSettings.OTHER_SENSORS_OFF.registerObserver(sse.context, sse.bgHandler,
                setting -> update(sse));
    }

    private static void update(SystemServerExt sse) {
        boolean off = ExtSettings.OTHER_SENSORS_OFF.get(sse.context);
        Slog.d(TAG, "other sensors off: " + off);
        SystemProperties.set(PROPERTY, off ? "1" : "0");
    }
}
