package android.app.automation;

import android.app.automation.AutomationResult;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.IAutomationCallback;

/** @hide */
interface IAutomationManager {
    AutomationResult registerRule(in AutomationRule rule);
    AutomationResult updateRule(in AutomationRule rule);
    AutomationResult removeRule(int ruleId);
    AutomationResult setRuleEnabled(int ruleId, boolean enabled);

    List<AutomationRule> getRules();
    AutomationRule getRule(int ruleId);
    List<AutomationTypeDescriptor> getAvailableTypes();
    List<String> getRuleHistory(int ruleId);

    void setGlobalPaused(boolean paused);
    boolean isGlobalPaused();

    void registerCallback(IAutomationCallback callback);
    void unregisterCallback(IAutomationCallback callback);
}
