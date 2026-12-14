package android.ext;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.SystemApi;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@SystemApi
public interface KnownSystemPackage {
    int SETTINGS = 0;
    int SHELL = 1;
    int SYSTEM_UI = 2;
    int SETUP_WIZARD = 3;
    @Hide
    int NFC = 4;
    @Hide
    int FIREWALL = 5;

    @Hide
    @IntDef(value = {
            SETTINGS,
            SHELL,
            SYSTEM_UI,
            SETUP_WIZARD,
            NFC,
            FIREWALL,
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface Enum {}
}
