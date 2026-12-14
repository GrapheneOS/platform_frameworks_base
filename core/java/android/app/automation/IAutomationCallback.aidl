package android.app.automation;

import android.app.automation.AutomationResult;

/** @hide */
oneway interface IAutomationCallback {
    void onRuleExecuted(int ruleId, in AutomationResult result);
    void onRuleBlocked(int ruleId, String reason);
}
