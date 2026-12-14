package com.android.server.automation.trigger;

import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Handler;

import java.util.HashSet;
import java.util.Set;

/** Fires when mobile data becomes available or unavailable. Param "state" like other on/off triggers. */
public class AutomationMobileDataTriggerMonitor extends AutomationTriggerMonitor {
    private ConnectivityManager mCm;
    private ConnectivityManager.NetworkCallback mCallback;
    private final Set<Network> mNetworks = new HashSet<>();
    private Boolean mLastAvailable;

    @Override public String getType() { return AutomationTypes.TRIGGER_MOBILE_DATA; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Mobile data available/unavailable").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Available", "Unavailable")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mCm = context.getSystemService(ConnectivityManager.class);
        mNetworks.clear();
        mLastAvailable = null;
        NetworkRequest req = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        mCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                mNetworks.add(network);
                report(listener);
            }
            @Override public void onLost(Network network) {
                mNetworks.remove(network);
                report(listener);
            }
        };
        mCm.registerNetworkCallback(req, mCallback, handler);
        // Callbacks for networks that already exist arrive right after registration;
        // settle the initial state before reporting changes.
        handler.postDelayed(() -> {
            if (mLastAvailable == null) mLastAvailable = !mNetworks.isEmpty();
        }, 2000);
    }

    private void report(Listener listener) {
        boolean available = !mNetworks.isEmpty();
        if (mLastAvailable == null) return;   // still settling
        if (mLastAvailable == available) return;
        mLastAvailable = available;
        Bundle e = new Bundle();
        e.putBoolean("on", available);
        listener.onTriggered(getType(), e);
    }

    @Override
    public void stop() {
        if (mCallback != null) {
            mCm.unregisterNetworkCallback(mCallback);
            mCallback = null;
        }
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return AutomationBroadcastTriggerMonitor.matchOnOff(spec, event);
    }
}
