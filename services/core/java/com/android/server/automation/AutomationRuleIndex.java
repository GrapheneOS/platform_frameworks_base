package com.android.server.automation;

import android.app.automation.AutomationRule;
import android.app.automation.AutomationTriggerSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable snapshot index: trigger type -> enabled rules that use it (priority order). */
public class AutomationRuleIndex {
    private volatile Map<String, List<AutomationRule>> mRulesByTrigger = Collections.emptyMap();
    private volatile Map<String, List<AutomationTriggerSpec>> mSpecsByTrigger = Collections.emptyMap();

    public void rebuild(Collection<AutomationRule> rules) {
        Map<String, List<AutomationRule>> byTrigger = new HashMap<>();
        Map<String, List<AutomationTriggerSpec>> specs = new HashMap<>();
        for (AutomationRule r : rules) {
            if (!r.enabled) continue;
            Set<String> seen = new HashSet<>();
            for (AutomationTriggerSpec t : r.triggers) {
                specs.computeIfAbsent(t.type, k -> new ArrayList<>()).add(t);
                if (seen.add(t.type)) {
                    byTrigger.computeIfAbsent(t.type, k -> new ArrayList<>()).add(r);
                }
            }
        }
        for (List<AutomationRule> list : byTrigger.values()) {
            list.sort((a, b) -> Integer.compare(b.priority, a.priority));
        }
        mRulesByTrigger = byTrigger;
        mSpecsByTrigger = specs;
    }

    public List<AutomationRule> getRules(String triggerType) {
        List<AutomationRule> l = mRulesByTrigger.get(triggerType);
        return l == null ? Collections.emptyList() : l;
    }

    /** Trigger types needed by enabled rules, with every spec that uses each type. */
    public Map<String, List<AutomationTriggerSpec>> getNeededSpecs() {
        return mSpecsByTrigger;
    }
}
