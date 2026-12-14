package android.ext;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.content.Context;
import android.content.res.Resources;

import com.android.internal.R;

@SystemApi
public final class KnownSystemPackages {
    private static volatile KnownSystemPackages INSTANCE;

    @NonNull
    public static KnownSystemPackages get(@NonNull Context ctx) {
        var cache = INSTANCE;
        if (cache != null) {
            return cache;
        }
        return INSTANCE = new KnownSystemPackages(ctx);
    }

    @NonNull public final String contactsProvider;
    @NonNull public final String callLogProvider;
    @NonNull public final String calendarProvider;
    @NonNull public final String smsProvider;
    @NonNull public final String launcher;
    @NonNull public final String mediaProvider;
    @Hide @NonNull public final String nfc;
    @Hide @NonNull public final String firewall;
    @NonNull public final String permissionController;
    @NonNull public final String settings;
    @NonNull public final String setupWizard;
    @NonNull public final String shell;
    @NonNull public final String systemUi;

    private KnownSystemPackages(Context ctx) {
        Resources res = ctx.getResources();
        contactsProvider = "com.android.providers.contacts";
        callLogProvider = "com.android.providers.contacts";
        calendarProvider = "com.android.providers.calendar";
        smsProvider = "com.android.providers.telephony";
        launcher = "com.android.launcher3";
        mediaProvider = "com.android.providers.media.module";
        nfc = "com.android.nfc";
        firewall = "com.graphium.firewall";
        permissionController = "com.android.permissioncontroller";
        settings = "com.android.settings";
        setupWizard = "app.grapheneos.setupwizard";
        shell = "com.android.shell";
        systemUi = res.getString(R.string.config_systemUi);
    }

    @NonNull
    public String getById(@KnownSystemPackage.Enum int id) {
        return switch (id) {
            case KnownSystemPackage.NFC -> nfc;
            case KnownSystemPackage.FIREWALL -> firewall;
            case KnownSystemPackage.SETTINGS -> settings;
            case KnownSystemPackage.SETUP_WIZARD -> setupWizard;
            case KnownSystemPackage.SHELL -> shell;
            case KnownSystemPackage.SYSTEM_UI -> systemUi;
            default -> throw new IllegalArgumentException();
        };
    }
}
