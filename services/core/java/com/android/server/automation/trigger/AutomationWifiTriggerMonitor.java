package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TransportInfo;
import android.net.wifi.WifiInfo;
import android.os.Bundle;
import android.os.Handler;

/**
 * Fires when Wi-Fi connects or disconnects.
 * Params: "state" 0 any / 1 connected / 2 disconnected; "ssid" optional (exact match).
 */
public class AutomationWifiTriggerMonitor extends AutomationTriggerMonitor {
    private ConnectivityManager mCm;
    private ConnectivityManager.NetworkCallback mCallback;
    private boolean mConnected;
    private String mLastSsid = "";

    @Override public String getType() { return AutomationTypes.TRIGGER_WIFI; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Wi-Fi connects/disconnects").setCategory("Connectivity")
                .addEnum("state", "When", "Any change", "Connected", "Disconnected")
                .addWifiNetwork("ssid", "Network name (optional)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mCm = context.getSystemService(ConnectivityManager.class);
        mConnected = false;
        NetworkRequest req = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        // FLAG_INCLUDE_LOCATION_INFO (Android 12+) lets us read the SSID.
        mCallback = new ConnectivityManager.NetworkCallback(
                ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
                if (mConnected) return;
                mConnected = true;
                mLastSsid = ssidOf(caps);
                fire(listener, true, mLastSsid);
            }
            @Override public void onLost(Network n) {
                if (!mConnected) return;
                mConnected = false;
                fire(listener, false, mLastSsid);
            }
        };
        mCm.registerNetworkCallback(req, mCallback, handler);
    }

    private void fire(Listener l, boolean connected, String ssid) {
        Bundle e = new Bundle();
        e.putBoolean("connected", connected);
        e.putString("ssid", ssid == null ? "" : ssid);
        l.onTriggered(getType(), e);
    }

    private static String ssidOf(NetworkCapabilities caps) {
        TransportInfo ti = caps.getTransportInfo();
        if (ti instanceof WifiInfo) {
            String s = ((WifiInfo) ti).getSSID();
            if (s != null && !"<unknown ssid>".equals(s)) {
                if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) {
                    s = s.substring(1, s.length() - 1);
                }
                return s;
            }
        }
        return "";
    }

    @Override
    public void stop() {
        if (mCm != null && mCallback != null) {
            mCm.unregisterNetworkCallback(mCallback);
        }
        mCallback = null;
        mConnected = false;
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int state = AutomationParams.getInt(spec.params, "state", 0);
        boolean connected = event.getBoolean("connected");
        if (state == 1 && !connected) return false;
        if (state == 2 && connected) return false;
        String want = AutomationParams.getString(spec.params, "ssid", "");
        return want.isEmpty() || want.equals(event.getString("ssid", ""));
    }
}
