package com.android.server.automation;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.UserHandle;

/** Tells the service when the foreground user changes so it can load that user's rules. */
public class AutomationUserSwitchHandler extends BroadcastReceiver {
    public interface Listener {
        void onUserSwitched(int userId);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Listener mListener;

    public AutomationUserSwitchHandler(Context context, Handler handler, Listener listener) {
        mContext = context;
        mHandler = handler;
        mListener = listener;
    }

    public void register() {
        mContext.registerReceiverForAllUsers(this,
                new IntentFilter(Intent.ACTION_USER_SWITCHED), null, mHandler);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        int userId = intent.getIntExtra(Intent.EXTRA_USER_HANDLE, UserHandle.USER_NULL);
        if (userId != UserHandle.USER_NULL) mListener.onUserSwitched(userId);
    }
}
