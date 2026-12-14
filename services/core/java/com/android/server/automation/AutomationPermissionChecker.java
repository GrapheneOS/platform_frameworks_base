package com.android.server.automation;

import android.app.automation.AutomationRule;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.UserHandle;

/** All caller / owner permission decisions live here. */
public class AutomationPermissionChecker {
    /** Package name of the Automation client app (treated as trusted). */
    public static final String AUTOMATION_APP_PACKAGE = "com.android.automation";

    private final Context mContext;

    public AutomationPermissionChecker(Context context) {
        mContext = context;
    }

    public boolean isSystemUid(int uid) {
        int appId = UserHandle.getAppId(uid);
        return appId == Process.SYSTEM_UID || appId == Process.ROOT_UID || appId == Process.SHELL_UID;
    }

    public String getPackage(int uid) {
        String[] pkgs = mContext.getPackageManager().getPackagesForUid(uid);
        return (pkgs != null && pkgs.length > 0) ? pkgs[0] : null;
    }

    /** System, or the built-in Automation app. */
    public boolean isPrivilegedCaller(int uid) {
        return isSystemUid(uid) || AUTOMATION_APP_PACKAGE.equals(getPackage(uid));
    }

    /** Owner or system may read/modify a rule. */
    public boolean canAccessRule(AutomationRule rule, int callingUid) {
        return isSystemUid(callingUid) || rule.ownerUid == callingUid;
    }

    /**
     * True if the rule owner may run an action that needs {@code permission}.
     * The trusted Automation app and system uids are always allowed because the
     * user created the rule through the trusted UI.
     */
    public boolean ownerHolds(int ownerUid, String ownerPackage, String permission) {
        if (permission == null) return true;
        if (isPrivilegedCaller(ownerUid)) return true;
        if (ownerPackage == null) return false;
        return mContext.getPackageManager().checkPermission(permission, ownerPackage)
                == PackageManager.PERMISSION_GRANTED;
    }
}
