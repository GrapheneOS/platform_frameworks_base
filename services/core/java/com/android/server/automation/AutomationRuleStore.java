package com.android.server.automation;

import android.app.automation.AutomationActionSpec;
import android.app.automation.AutomationConditionGroup;
import android.app.automation.AutomationConditionSpec;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTriggerSpec;
import android.os.Bundle;
import android.os.Environment;
import android.util.AtomicFile;
import android.util.Slog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/** Persists rules as JSON, one atomic file per user: /data/system/automation/rules_<user>.json */
public class AutomationRuleStore {
    private static final String TAG = "AutomationRuleStore";
    private static final int SCHEMA_VERSION = 1;

    private final File mDir;

    public AutomationRuleStore() {
        mDir = new File(Environment.getDataSystemDirectory(), "automation");
        mDir.mkdirs();
    }

    private AtomicFile fileFor(int userId) {
        return new AtomicFile(new File(mDir, "rules_" + userId + ".json"));
    }

    public List<AutomationRule> load(int userId) {
        List<AutomationRule> out = new ArrayList<>();
        AtomicFile f = fileFor(userId);
        if (!f.getBaseFile().exists()) return out;
        try {
            String text = new String(f.readFully(), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(text);
            JSONArray arr = root.optJSONArray("rules");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                try {
                    out.add(ruleFromJson(arr.getJSONObject(i)));
                } catch (JSONException e) {
                    Slog.w(TAG, "Skipping corrupt rule at index " + i, e);
                }
            }
        } catch (IOException | JSONException e) {
            Slog.e(TAG, "Failed to load rules for user " + userId, e);
        }
        return out;
    }

    public void save(int userId, Collection<AutomationRule> rules) {
        AtomicFile f = fileFor(userId);
        FileOutputStream out = null;
        try {
            JSONObject root = new JSONObject();
            root.put("version", SCHEMA_VERSION);
            JSONArray arr = new JSONArray();
            for (AutomationRule r : rules) arr.put(ruleToJson(r));
            root.put("rules", arr);
            out = f.startWrite();
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            f.finishWrite(out);
        } catch (IOException | JSONException e) {
            Slog.e(TAG, "Failed to save rules for user " + userId, e);
            if (out != null) f.failWrite(out);
        }
    }

    // ------------------------------------------------------------------ JSON

    private static JSONObject ruleToJson(AutomationRule r) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", r.id);
        o.put("name", r.name);
        o.put("enabled", r.enabled);
        o.put("ownerPackage", r.ownerPackage);
        o.put("ownerUid", r.ownerUid);
        o.put("createdTime", r.createdTime);
        JSONArray triggers = new JSONArray();
        for (AutomationTriggerSpec t : r.triggers) {
            JSONObject to = new JSONObject();
            to.put("type", t.type);
            to.put("params", bundleToJson(t.params));
            triggers.put(to);
        }
        o.put("triggers", triggers);
        o.put("triggerMode", r.triggerMode);
        o.put("triggerWindowMillis", r.triggerWindowMillis);
        o.put("allow", groupToJson(r.allowConditions));
        o.put("restrict", groupToJson(r.restrictConditions));
        JSONArray actions = new JSONArray();
        for (AutomationActionSpec a : r.actions) {
            JSONObject ao = new JSONObject();
            ao.put("type", a.type);
            ao.put("params", bundleToJson(a.params));
            ao.put("delayMillis", a.delayMillis);
            actions.put(ao);
        }
        o.put("actions", actions);
        o.put("actionMode", r.actionMode);
        o.put("onActionFailure", r.onActionFailure);
        o.put("cooldownMillis", r.cooldownMillis);
        o.put("priority", r.priority);
        o.put("scheduleMode", r.scheduleMode);
        o.put("validFromMillis", r.validFromMillis);
        o.put("validUntilMillis", r.validUntilMillis);
        return o;
    }

    private static AutomationRule ruleFromJson(JSONObject o) throws JSONException {
        AutomationRule r = new AutomationRule();
        r.id = o.getInt("id");
        r.name = o.optString("name", "");
        r.enabled = o.optBoolean("enabled", true);
        r.ownerPackage = o.optString("ownerPackage", null);
        r.ownerUid = o.optInt("ownerUid", 0);
        r.createdTime = o.optLong("createdTime", 0);
        JSONArray triggers = o.optJSONArray("triggers");
        if (triggers != null) {
            for (int i = 0; i < triggers.length(); i++) {
                JSONObject to = triggers.getJSONObject(i);
                r.triggers.add(new AutomationTriggerSpec(to.getString("type"),
                        jsonToBundle(to.optJSONObject("params"))));
            }
        }
        r.triggerMode = o.optInt("triggerMode", AutomationRule.TRIGGER_MODE_ANY);
        r.triggerWindowMillis = o.optLong("triggerWindowMillis", 30_000L);
        r.allowConditions = groupFromJson(o.optJSONObject("allow"), AutomationConditionGroup.OP_AND);
        r.restrictConditions = groupFromJson(o.optJSONObject("restrict"), AutomationConditionGroup.OP_OR);
        JSONArray actions = o.optJSONArray("actions");
        if (actions != null) {
            for (int i = 0; i < actions.length(); i++) {
                JSONObject ao = actions.getJSONObject(i);
                r.actions.add(new AutomationActionSpec(ao.getString("type"),
                        jsonToBundle(ao.optJSONObject("params")), ao.optLong("delayMillis", 0)));
            }
        }
        r.actionMode = o.optInt("actionMode", AutomationRule.ACTION_MODE_SEQUENTIAL);
        r.onActionFailure = o.optInt("onActionFailure", AutomationRule.ON_FAILURE_CONTINUE);
        r.cooldownMillis = o.optLong("cooldownMillis", 0);
        r.priority = o.optInt("priority", 0);
        r.scheduleMode = o.optInt("scheduleMode", AutomationRule.SCHEDULE_FOREVER);
        r.validFromMillis = o.optLong("validFromMillis", 0);
        r.validUntilMillis = o.optLong("validUntilMillis", 0);
        return r;
    }

    private static JSONObject groupToJson(AutomationConditionGroup g) throws JSONException {
        JSONObject o = new JSONObject();
        if (g == null) return o;
        o.put("operator", g.operator);
        JSONArray leaves = new JSONArray();
        for (AutomationConditionSpec c : g.conditions) {
            JSONObject co = new JSONObject();
            co.put("type", c.type);
            co.put("params", bundleToJson(c.params));
            leaves.put(co);
        }
        o.put("conditions", leaves);
        JSONArray kids = new JSONArray();
        for (AutomationConditionGroup child : g.children) kids.put(groupToJson(child));
        o.put("children", kids);
        return o;
    }

    private static AutomationConditionGroup groupFromJson(JSONObject o, int defaultOp)
            throws JSONException {
        AutomationConditionGroup g = new AutomationConditionGroup(defaultOp);
        if (o == null) return g;
        g.operator = o.optInt("operator", defaultOp);
        JSONArray leaves = o.optJSONArray("conditions");
        if (leaves != null) {
            for (int i = 0; i < leaves.length(); i++) {
                JSONObject co = leaves.getJSONObject(i);
                g.conditions.add(new AutomationConditionSpec(co.getString("type"),
                        jsonToBundle(co.optJSONObject("params"))));
            }
        }
        JSONArray kids = o.optJSONArray("children");
        if (kids != null) {
            for (int i = 0; i < kids.length(); i++) {
                g.children.add(groupFromJson(kids.getJSONObject(i), AutomationConditionGroup.OP_AND));
            }
        }
        return g;
    }

    private static JSONObject bundleToJson(Bundle b) throws JSONException {
        JSONObject o = new JSONObject();
        if (b == null) return o;
        for (String k : b.keySet()) {
            Object v = b.get(k);
            if (v instanceof Boolean || v instanceof Integer || v instanceof Long
                    || v instanceof Double || v instanceof String) {
                o.put(k, v);
            } else if (v instanceof Float) {
                o.put(k, ((Float) v).doubleValue());
            }
        }
        return o;
    }

    private static Bundle jsonToBundle(JSONObject o) throws JSONException {
        Bundle b = new Bundle();
        if (o == null) return b;
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = o.get(k);
            if (v instanceof Boolean) b.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) b.putInt(k, (Integer) v);
            else if (v instanceof Long) b.putLong(k, (Long) v);
            else if (v instanceof Double) b.putDouble(k, (Double) v);
            else if (v instanceof String) b.putString(k, (String) v);
        }
        return b;
    }
}
