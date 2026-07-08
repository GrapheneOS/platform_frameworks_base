package android.app;

import android.annotation.Hide;

@Hide
public interface AppBindArgs {
    String KEY_GOS_PACKAGE_STATE = "gosPs";
    String KEY_SYSTEM_IDMAP_PATHS = "idmapPaths";
    String KEY_FLAGS_ARRAY = "flagsArr";

    int FLAGS_IDX_SPECIAL_RUNTIME_PERMISSIONS = 0;
    int FLAGS_IDX_HOOKED_LOCATION_MANAGER = 1;
    int FLAGS_IDX_DYN_CODE_LOADING = 2;
    int FLAGS_IDX_GSERVICES_FLAGS_REDIRECT = 3;

    int FLAGS_ARRAY_LEN = 10;
}
