package com.android.server;

import android.os.SystemProperties;

import java.util.function.Function;

/** Property conditions used by Motorola's unavailable-feature declarations. */
class UnavailableFeatureCondition {

    static boolean matches(String props, String values) {
        if (props == null || props.isEmpty()) {
            return true;
        }

        String[] names = props.split(",", -1);
        String[] expected = values == null || values.isEmpty() ? null : values.split(",", -1);
        if (expected != null && expected.length != names.length) {
            return false;
        }

        // Each property can independently veto the feature. An empty value
        // means that the property must be present and enabled for feature support.
        for (int i = 0; i < names.length; i++) {
            if (names[i].isEmpty()) {
                continue;
            }
            String actual = SystemProperties.get(names[i]);
            if (expected == null || expected[i].isEmpty()) {
                if (actual.isEmpty() || actual.equals("false") || actual.equals("none")) {
                    return true;
                }
            } else if (actual.equals(expected[i])) {
                return true;
            }
        }
        return false;
    }
}
