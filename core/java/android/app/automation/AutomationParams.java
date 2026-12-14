package android.app.automation;

import android.annotation.Hide;
import android.os.Bundle;

/**
 * Tolerant getters for spec parameters. Params restored from JSON can change
 * numeric type (Integer/Long/Double) so always read them through this class.
 */
@Hide
public final class AutomationParams {
    private AutomationParams() {}

    public static int getInt(Bundle b, String key, int def) {
        if (b == null) return def;
        Object v = b.get(key);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) {
            try { return Integer.parseInt(((String) v).trim()); } catch (NumberFormatException e) { }
        }
        return def;
    }

    public static long getLong(Bundle b, String key, long def) {
        if (b == null) return def;
        Object v = b.get(key);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try { return Long.parseLong(((String) v).trim()); } catch (NumberFormatException e) { }
        }
        return def;
    }

    public static double getDouble(Bundle b, String key, double def) {
        if (b == null) return def;
        Object v = b.get(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            try { return Double.parseDouble(((String) v).trim()); } catch (NumberFormatException e) { }
        }
        return def;
    }

    public static boolean getBoolean(Bundle b, String key, boolean def) {
        if (b == null) return def;
        Object v = b.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) return Boolean.parseBoolean((String) v);
        return def;
    }

    public static String getString(Bundle b, String key, String def) {
        if (b == null) return def;
        Object v = b.get(key);
        return v == null ? def : String.valueOf(v);
    }

    public static boolean has(Bundle b, String key) {
        return b != null && b.containsKey(key);
    }
}
