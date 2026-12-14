package com.android.server.automation.condition;

import android.app.automation.AutomationConditionGroup;
import android.app.automation.AutomationConditionSpec;
import android.content.Context;
import android.util.Slog;

/**
 * Evaluates a nested condition tree.
 *  AND: all leaves and child groups true.   OR: at least one true.
 *  NOT: none of them is true.
 * Unknown types and evaluator errors count as false.
 * Lists are short-circuited in order, so put cheap conditions first.
 */
public class AutomationConditionGroupEvaluator {
    private static final String TAG = "AutomationConditionGroupEvaluator";

    private final Context mContext;
    private final AutomationConditionRegistry mRegistry;

    public AutomationConditionGroupEvaluator(Context context, AutomationConditionRegistry registry) {
        mContext = context;
        mRegistry = registry;
    }

    public boolean evaluate(AutomationConditionGroup group) {
        if (group == null) return true;
        switch (group.operator) {
            case AutomationConditionGroup.OP_OR:
                for (AutomationConditionSpec c : group.conditions) {
                    if (evaluateLeaf(c)) return true;
                }
                for (AutomationConditionGroup child : group.children) {
                    if (!child.isEmpty() && evaluate(child)) return true;
                }
                return false;
            case AutomationConditionGroup.OP_NOT:
                for (AutomationConditionSpec c : group.conditions) {
                    if (evaluateLeaf(c)) return false;
                }
                for (AutomationConditionGroup child : group.children) {
                    if (!child.isEmpty() && evaluate(child)) return false;
                }
                return true;
            case AutomationConditionGroup.OP_AND:
            default:
                for (AutomationConditionSpec c : group.conditions) {
                    if (!evaluateLeaf(c)) return false;
                }
                for (AutomationConditionGroup child : group.children) {
                    if (!child.isEmpty() && !evaluate(child)) return false;
                }
                return true;
        }
    }

    private boolean evaluateLeaf(AutomationConditionSpec spec) {
        AutomationConditionEvaluator e = mRegistry.get(spec.type);
        if (e == null) {
            Slog.w(TAG, "Unknown condition type " + spec.type);
            return false;
        }
        try {
            return e.evaluate(mContext, spec.params);
        } catch (RuntimeException ex) {
            Slog.e(TAG, "Condition " + spec.type + " failed", ex);
            return false;
        }
    }
}
