package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;

/**
 * Fires on brightness changes.
 * Params: "event" 0 auto brightness turned on, 1 auto brightness turned off,
 *         2 level rises to or above, 3 level drops to or below; "percent" threshold.
 */
public class AutomationBrightnessTriggerMonitor extends AutomationTriggerMonitor {
    private static final Uri MODE_URI = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE);
    private static final Uri LEVEL_URI = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS);

    private Context mContext;
    private ContentObserver mObserver;
    private int mLastMode;
    private int mLastPercent;

    @Override public String getType() { return AutomationTypes.TRIGGER_BRIGHTNESS; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Brightness changes").setCategory("Display")
                .addEnum("event", "When", "Auto brightness turned on", "Auto brightness turned off",
                        "Level rises to or above", "Level drops to or below")
                .addInt("percent", "Level percent (for level events)")
                .build();
    }

    private int readMode() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                UserHandle.USER_CURRENT);
    }

    private int readPercent() {
        int v = Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS, 128, UserHandle.USER_CURRENT);
        return v * 100 / 255;
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mLastMode = readMode();
        mLastPercent = readPercent();
        mObserver = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange, Uri uri) {
                Bundle e = new Bundle();
                if (MODE_URI.equals(uri)) {
                    int mode = readMode();
                    if (mode == mLastMode) return;
                    mLastMode = mode;
                    e.putString("kind", "mode");
                    e.putBoolean("auto", mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
                } else {
                    int pct = readPercent();
                    if (pct == mLastPercent) return;
                    e.putString("kind", "level");
                    e.putInt("percent", pct);
                    e.putInt("prevPercent", mLastPercent);
                    mLastPercent = pct;
                }
                listener.onTriggered(getType(), e);
            }
        };
        ContentResolver cr = context.getContentResolver();
        cr.registerContentObserver(MODE_URI, false, mObserver, UserHandle.USER_ALL);
        cr.registerContentObserver(LEVEL_URI, false, mObserver, UserHandle.USER_ALL);
    }

    @Override
    public void stop() {
        if (mObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserver = null;
        }
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int kind = AutomationParams.getInt(spec.params, "event", 0);
        if (kind <= 1) {
            return "mode".equals(event.getString("kind")) && event.getBoolean("auto") == (kind == 0);
        }
        if (!"level".equals(event.getString("kind"))) return false;
        int threshold = AutomationParams.getInt(spec.params, "percent", 50);
        int cur = event.getInt("percent");
        int prev = event.getInt("prevPercent");
        return kind == 2 ? (cur >= threshold && prev < threshold)
                         : (cur <= threshold && prev > threshold);
    }
}
