package com.android.server.automation.trigger;

import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;

import java.util.List;

/**
 * Base class of every trigger. A monitor is started only while at least one enabled
 * rule uses its type, and stopped when none do.
 */
public abstract class AutomationTriggerMonitor {
    public interface Listener {
        void onTriggered(String type, Bundle event);
    }

    /** Type string, e.g. AutomationTypes.TRIGGER_WIFI. */
    public abstract String getType();

    /** Label and parameters for the UI. */
    public abstract AutomationTypeDescriptor getDescriptor();

    /** Start listening. Call listener.onTriggered(getType(), event) when something happens. */
    public abstract void start(Context context, Handler handler, Listener listener);

    /** Stop listening and release every receiver/listener. */
    public abstract void stop();

    /**
     * Called whenever the set of enabled rules changes, with every spec of this type
     * (used by monitors that need the parameters, like time and location).
     */
    public void onSpecsChanged(List<AutomationTriggerSpec> specs) {}

    /** True if the event satisfies the rule's trigger parameters. Default: always. */
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return true;
    }
}
