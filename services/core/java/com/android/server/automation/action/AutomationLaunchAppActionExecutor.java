package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;

/** Param "package": package name of the app to open. */
public class AutomationLaunchAppActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_LAUNCH_APP; }

    @Override public String getRequiredPermission() { return null; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Open an app").setCategory("Apps")
                .addString("package", "Package name")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        String pkg = AutomationParams.getString(params, "package", null);
        if (pkg == null || pkg.isEmpty()) {
            return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, "no package");
        }
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            return AutomationResult.failure(AutomationErrorCodes.NOT_FOUND, "no launcher activity for " + pkg);
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivityAsUser(launch, UserHandle.CURRENT);
        return AutomationResult.success();
    }
}
