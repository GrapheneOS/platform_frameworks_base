package com.android.server.automation.action;

import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationParams;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;

/**
 * Params "action" (string) and "package" (optional, restricts the receiver).
 * Because the broadcast is sent by system_server, actions starting with "android." or
 * "com.android." are refused unless the rule owner is a system uid (spoofing protection).
 */
public class AutomationBroadcastActionExecutor implements AutomationActionExecutor {
    @Override public String getType() { return AutomationTypes.ACTION_BROADCAST; }

    @Override public String getRequiredPermission() { return null; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_ACTION)
                .setLabel("Send a broadcast").setCategory("Apps")
                .addString("action", "Intent action")
                .addString("package", "Target package (optional)")
                .build();
    }

    @Override
    public AutomationResult execute(Context context, Bundle params, Bundle event) {
        String action = AutomationParams.getString(params, "action", null);
        if (action == null || action.isEmpty()) {
            return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, "no action");
        }
        int ownerUid = AutomationParams.getInt(params, AutomationTypes.EXTRA_OWNER_UID, -1);
        boolean systemOwner = UserHandle.getAppId(ownerUid) == Process.SYSTEM_UID;
        if (!systemOwner && (action.startsWith("android.") || action.startsWith("com.android."))) {
            return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED,
                    "protected action namespace");
        }
        Intent i = new Intent(action);
        String pkg = AutomationParams.getString(params, "package", "");
        if (!pkg.isEmpty()) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        context.sendBroadcastAsUser(i, UserHandle.CURRENT);
        return AutomationResult.success();
    }
}
