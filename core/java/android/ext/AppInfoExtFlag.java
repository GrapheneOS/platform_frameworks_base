package android.ext;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.SystemApi;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@SystemApi
public interface AppInfoExtFlag {
    /* SysApi */ int HAS_GMSCORE_CLIENT_LIBRARY = 0;
    @Hide int ALLOW_HIDDEN_APIS = 1;

    @Hide
    @IntDef(value = {
            HAS_GMSCORE_CLIENT_LIBRARY,
            ALLOW_HIDDEN_APIS,
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface Enum {}
}
