package com.android.server.automation;

import android.app.automation.AutomationActionSpec;
import android.app.automation.AutomationConditionGroup;
import android.app.automation.AutomationConditionSpec;
import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTriggerSpec;

import com.android.server.automation.action.AutomationActionExecutor;
import com.android.server.automation.action.AutomationActionRegistry;
import com.android.server.automation.condition.AutomationConditionRegistry;
import com.android.server.automation.trigger.AutomationTriggerRegistry;

/** Checks a rule before it is stored: known types, limits, owner permissions. */
public class AutomationRuleValidator {
    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_RULES_PER_OWNER = 50;
    static final int MAX_TRIGGERS = 10;
    static final int MAX_ACTIONS = 20;
    static final int MAX_GROUP_DEPTH = 4;
    static final int MAX_LEAVES = 20;
    static final long MAX_DELAY_MS = 60L * 60L * 1000L;
    static final long MAX_WINDOW_MS = 10L * 60L * 1000L;

    private final AutomationTriggerRegistry mTriggers;
    private final AutomationConditionRegistry mConditions;
    private final AutomationActionRegistry mActions;
    private final AutomationPermissionChecker mPermissions;

    public AutomationRuleValidator(AutomationTriggerRegistry triggers,
            AutomationConditionRegistry conditions, AutomationActionRegistry actions,
            AutomationPermissionChecker permissions) {
        mTriggers = triggers;
        mConditions = conditions;
        mActions = actions;
        mPermissions = permissions;
    }

    private static AutomationResult invalid(String msg) {
        return AutomationResult.failure(AutomationErrorCodes.INVALID_RULE, msg);
    }

    public AutomationResult validate(AutomationRule r, int ownerUid, String ownerPackage,
            int existingCountForOwner) {
        if (r == null) return invalid("rule is null");
        if (r.name == null || r.name.trim().isEmpty() || r.name.length() > MAX_NAME_LENGTH) {
            return invalid("name must be 1-" + MAX_NAME_LENGTH + " characters");
        }
        if (existingCountForOwner >= MAX_RULES_PER_OWNER) {
            return AutomationResult.failure(AutomationErrorCodes.LIMIT_REACHED,
                    "too many rules for this app");
        }

        // Triggers
        if (r.triggers == null || r.triggers.isEmpty() || r.triggers.size() > MAX_TRIGGERS) {
            return invalid("rule needs 1-" + MAX_TRIGGERS + " triggers");
        }
        for (AutomationTriggerSpec t : r.triggers) {
            if (t == null || t.type == null || !mTriggers.has(t.type)) {
                return AutomationResult.failure(AutomationErrorCodes.UNKNOWN_TYPE,
                        "unknown trigger type: " + (t == null ? null : t.type));
            }
        }
        if (r.triggerMode != AutomationRule.TRIGGER_MODE_ANY
                && r.triggerMode != AutomationRule.TRIGGER_MODE_ALL) {
            return invalid("bad triggerMode");
        }
        if (r.triggerMode == AutomationRule.TRIGGER_MODE_ALL
                && (r.triggerWindowMillis <= 0 || r.triggerWindowMillis > MAX_WINDOW_MS)) {
            return invalid("triggerWindowMillis must be 1.." + MAX_WINDOW_MS);
        }

        // Schedule
        if (r.scheduleMode != AutomationRule.SCHEDULE_FOREVER
                && r.scheduleMode != AutomationRule.SCHEDULE_ONCE
                && r.scheduleMode != AutomationRule.SCHEDULE_DATE_RANGE) {
            return invalid("bad scheduleMode");
        }
        if (r.scheduleMode == AutomationRule.SCHEDULE_DATE_RANGE
                && r.validFromMillis > 0 && r.validUntilMillis > 0
                && r.validUntilMillis < r.validFromMillis) {
            return invalid("the end date is before the start date");
        }

        // Conditions
        AutomationResult g = validateGroup(r.allowConditions);
        if (!g.success) return g;
        g = validateGroup(r.restrictConditions);
        if (!g.success) return g;

        // Actions
        if (r.actions == null || r.actions.isEmpty() || r.actions.size() > MAX_ACTIONS) {
            return invalid("rule needs 1-" + MAX_ACTIONS + " actions");
        }
        for (AutomationActionSpec a : r.actions) {
            if (a == null || a.type == null) return invalid("action without type");
            AutomationActionExecutor ex = mActions.get(a.type);
            if (ex == null) {
                return AutomationResult.failure(AutomationErrorCodes.UNKNOWN_TYPE,
                        "unknown action type: " + a.type);
            }
            if (a.delayMillis < 0 || a.delayMillis > MAX_DELAY_MS) {
                return invalid("action delay must be 0.." + MAX_DELAY_MS);
            }
            if (!mPermissions.ownerHolds(ownerUid, ownerPackage, ex.getRequiredPermission())) {
                return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED,
                        ownerPackage + " lacks " + ex.getRequiredPermission() + " for " + a.type);
            }
        }
        if (r.actionMode != AutomationRule.ACTION_MODE_SEQUENTIAL
                && r.actionMode != AutomationRule.ACTION_MODE_PARALLEL) {
            return invalid("bad actionMode");
        }
        if (r.onActionFailure < AutomationRule.ON_FAILURE_CONTINUE
                || r.onActionFailure > AutomationRule.ON_FAILURE_ROLLBACK) {
            return invalid("bad onActionFailure");
        }
        if (r.cooldownMillis < 0) return invalid("cooldown must be >= 0");
        return AutomationResult.success();
    }

    private AutomationResult validateGroup(AutomationConditionGroup g) {
        if (g == null) return AutomationResult.success();
        if (g.depth() > MAX_GROUP_DEPTH || g.countLeaves() > MAX_LEAVES) {
            return AutomationResult.failure(AutomationErrorCodes.TOO_COMPLEX,
                    "conditions too complex (max depth " + MAX_GROUP_DEPTH
                            + ", max conditions " + MAX_LEAVES + ")");
        }
        return validateLeaves(g);
    }

    private AutomationResult validateLeaves(AutomationConditionGroup g) {
        for (AutomationConditionSpec c : g.conditions) {
            if (c == null || c.type == null || !mConditions.has(c.type)) {
                return AutomationResult.failure(AutomationErrorCodes.UNKNOWN_TYPE,
                        "unknown condition type: " + (c == null ? null : c.type));
            }
        }
        for (AutomationConditionGroup child : g.children) {
            AutomationResult r = validateLeaves(child);
            if (!r.success) return r;
        }
        return AutomationResult.success();
    }
}
