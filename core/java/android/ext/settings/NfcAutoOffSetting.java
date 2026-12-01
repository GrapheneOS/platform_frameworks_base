package android.ext.settings;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.provider.Settings;

import static android.annotation.SystemApi.Client.MODULE_LIBRARIES;

@SystemApi(client = MODULE_LIBRARIES)
public class NfcAutoOffSetting {

    @Hide
    public static final IntSetting SETTING = new IntSetting(
            Setting.Scope.GLOBAL, Settings.Global.NFC_AUTO_OFF, 0 /* off by default */);

    /** Time in milliseconds before an enabled NFC adapter is turned off, or 0 for never. */
    public static int getValue(@NonNull Context ctx) {
        return SETTING.get(ctx);
    }

    public static void registerObserver(@NonNull Context ctx, @NonNull Handler handler, @NonNull Runnable callback) {
        ctx.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.NFC_AUTO_OFF), false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        callback.run();
                    }
                });
    }

    private NfcAutoOffSetting() {}
}
