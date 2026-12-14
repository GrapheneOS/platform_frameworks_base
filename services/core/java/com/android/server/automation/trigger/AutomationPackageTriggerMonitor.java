package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;

/**
 * Fires when an app is installed or removed.
 * Params: "action" 0 any / 1 installed / 2 removed; "package" optional (exact match).
 */
public class AutomationPackageTriggerMonitor extends AutomationTriggerMonitor {
    private Context mContext;
    private BroadcastReceiver mReceiver;

    @Override public String getType() { return AutomationTypes.TRIGGER_PACKAGE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("App installed/removed").setCategory("Apps")
                .addEnum("action", "When", "Any", "Installed", "Removed")
                .addString("package", "Package name (optional)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                Uri data = intent.getData();
                if (data == null) return;
                boolean added = Intent.ACTION_PACKAGE_ADDED.equals(intent.getAction());
                if (!added && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
                Bundle e = new Bundle();
                e.putString("package", data.getSchemeSpecificPart());
                e.putBoolean("added", added);
                listener.onTriggered(getType(), e);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        context.registerReceiverForAllUsers(mReceiver, f, null, handler);
    }

    @Override
    public void stop() {
        if (mReceiver != null) {
            mContext.unregisterReceiver(mReceiver);
            mReceiver = null;
        }
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int action = AutomationParams.getInt(spec.params, "action", 0);
        boolean added = event.getBoolean("added");
        if (action == 1 && !added) return false;
        if (action == 2 && added) return false;
        String want = AutomationParams.getString(spec.params, "package", "");
        return want.isEmpty() || want.equals(event.getString("package", ""));
    }
}
