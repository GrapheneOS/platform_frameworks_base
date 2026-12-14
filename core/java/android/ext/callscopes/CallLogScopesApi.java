package android.ext.callscopes;

import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.content.ComponentName;
import android.content.Intent;
import android.provider.CallLog;

@SystemApi
public final class CallLogScopesApi {

    public static final String ACTION_NOTIFY_CONTENT_OBSERVERS =
            "android.ext.callscopes.action.NOTIFY_CONTENT_OBSERVERS";

    public static final String SCOPED_CALL_LOG_PROVIDER_AUTHORITY = CallLog.AUTHORITY + ".scoped";

    // ScopedCallLogProvider method IDs, callable only by PermissionController
    public static final String METHOD_GET_VIEW_MODEL = "get_view_model";
    public static final String METHOD_GET_RECENT_CALLS = "get_recent_calls";

    // keys for Bundles returned from ScopedCallLogProvider methods
    public static final String KEY_RESULT = "result";

    @NonNull
    public static Intent createConfigActivityIntent(@NonNull String targetPkg) {
        var i = new Intent();
        String pkg = "com.android.permissioncontroller";
        i.setComponent(ComponentName.createRelative(pkg, ".callscopes.CallLogScopesActivity"));
        i.putExtra(Intent.EXTRA_PACKAGE_NAME, targetPkg);
        return i;
    }

    private CallLogScopesApi() {}
}
