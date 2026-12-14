package com.android.server.automation;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Handler;

/** Disables rules whose owner app was uninstalled. */
public class AutomationPackageCleanupReceiver extends BroadcastReceiver {
    public interface Listener {
        void onPackageRemoved(String packageName, int uid);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Listener mListener;

    public AutomationPackageCleanupReceiver(Context context, Handler handler, Listener listener) {
        mContext = context;
        mHandler = handler;
        mListener = listener;
    }

    public void register() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        filter.addDataScheme("package");
        mContext.registerReceiverForAllUsers(this, filter, null, mHandler);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Uri data = intent.getData();
        if (data == null) return;
        String pkg = data.getSchemeSpecificPart();
        int uid = intent.getIntExtra(Intent.EXTRA_UID, -1);
        if (pkg != null && uid >= 0) mListener.onPackageRemoved(pkg, uid);
    }
}
