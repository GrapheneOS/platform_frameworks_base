package android.ext.calscopes;

import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.content.ComponentName;
import android.content.Intent;
import android.provider.CalendarContract;

@SystemApi
public final class CalendarScopesApi {
    public static final String ACTION_NOTIFY_CONTENT_OBSERVERS =
            "android.ext.calscopes.action.NOTIFY_CONTENT_OBSERVERS";

    public static final String SCOPED_CALENDAR_PROVIDER_AUTHORITY =
            CalendarContract.AUTHORITY + ".scoped";

    // ScopedCalendarProvider method IDs, callable only by PermissionController
    public static final String METHOD_GET_VIEW_MODEL = "get_view_model";
    public static final String METHOD_GET_CALENDARS = "get_calendars";
    public static final String METHOD_GET_UPCOMING_EVENTS = "get_upcoming_events";

    // keys for Bundles returned from ScopedCalendarProvider methods
    public static final String KEY_RESULT = "result";

    @NonNull
    public static Intent createConfigActivityIntent(@NonNull String targetPkg) {
        var i = new Intent();
        String pkg = "com.android.permissioncontroller";
        i.setComponent(ComponentName.createRelative(pkg, ".calscopes.CalendarScopesActivity"));
        i.putExtra(Intent.EXTRA_PACKAGE_NAME, targetPkg);
        return i;
    }

    private CalendarScopesApi() {}
}
