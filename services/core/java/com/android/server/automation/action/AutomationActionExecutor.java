package com.android.server.automation.action;

import android.app.automation.AutomationResult;
import android.app.automation.AutomationTypeDescriptor;
import android.content.Context;
import android.os.Bundle;

/**
 * One action. The same {@code params} Bundle instance is passed to execute() and later to
 * rollback(), so an executor may store the previous state in it (keys starting with "_").
 * The service also injects AutomationTypes.EXTRA_OWNER_UID / EXTRA_OWNER_PACKAGE / EXTRA_RULE_ID.
 */
public interface AutomationActionExecutor {
    /** Type string, e.g. AutomationTypes.ACTION_WIFI. */
    String getType();

    /** Label and parameters for the UI. */
    AutomationTypeDescriptor getDescriptor();

    /** Permission the rule owner must hold, or null if none. */
    String getRequiredPermission();

    /** Do the work. Runs on a worker thread with a timeout. Should be idempotent. */
    AutomationResult execute(Context context, Bundle params, Bundle triggerEvent);

    /** Undo execute(). Optional. Called only when the rule's failure policy is ROLLBACK. */
    default void rollback(Context context, Bundle params) {}
}
