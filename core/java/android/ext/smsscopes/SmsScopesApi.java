package android.ext.smsscopes;

import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.content.ComponentName;
import android.content.Intent;

@SystemApi
public final class SmsScopesApi {
    public static final String ACTION_NOTIFY_CONTENT_OBSERVERS =
            "android.ext.smsscopes.action.NOTIFY_CONTENT_OBSERVERS";

    // the "sms", "mms" and "mms-sms" authorities are redirected to these
    public static final String SCOPED_SMS_PROVIDER_AUTHORITY = "sms.scoped";
    public static final String SCOPED_MMS_PROVIDER_AUTHORITY = "mms.scoped";
    public static final String SCOPED_MMS_SMS_PROVIDER_AUTHORITY = "mms-sms.scoped";

    // ScopedSmsProvider method IDs, callable only by PermissionController
    public static final String METHOD_GET_VIEW_MODEL = "get_view_model";
    public static final String METHOD_GET_THREADS = "get_threads";

    // keys for Bundles returned from ScopedSmsProvider methods
    public static final String KEY_RESULT = "result";

    @NonNull
    public static Intent createConfigActivityIntent(@NonNull String targetPkg) {
        var i = new Intent();
        String pkg = "com.android.permissioncontroller";
        i.setComponent(ComponentName.createRelative(pkg, ".smsscopes.SmsScopesActivity"));
        i.putExtra(Intent.EXTRA_PACKAGE_NAME, targetPkg);
        return i;
    }

    private SmsScopesApi() {}
}
