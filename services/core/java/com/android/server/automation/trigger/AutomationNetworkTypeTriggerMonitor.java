package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;

/**
 * Fires when the mobile network generation changes: 5G, 4G (LTE), 3G, 2G or no service.
 * Params: "network" which generation (0 5G, 1 4G/LTE, 2 3G, 3 2G, 4 no service);
 *         "event" 0 connects to it, 1 leaves it.
 * 5G includes 5G NSA (reported as LTE with a 5G display override) and standalone 5G.
 */
public class AutomationNetworkTypeTriggerMonitor extends AutomationTriggerMonitor {
    static final int GEN_5G = 0;
    static final int GEN_4G = 1;
    static final int GEN_3G = 2;
    static final int GEN_2G = 3;
    static final int GEN_NONE = 4;

    private Context mContext;
    private TelephonyManager mTelephony;
    private TelephonyCallback mCallback;
    private int mLast = -1;

    @Override public String getType() { return AutomationTypes.TRIGGER_NETWORK_TYPE; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Mobile network type").setCategory("Connectivity")
                .addEnum("network", "Network", "5G", "4G / LTE", "3G", "2G", "No service")
                .addEnum("event", "When", "Connects to it", "Leaves it")
                .build();
    }

    private static class DisplayInfoCallback extends TelephonyCallback
            implements TelephonyCallback.DisplayInfoListener {
        private final AutomationNetworkTypeTriggerMonitor mMonitor;
        private final AutomationTriggerMonitor.Listener mTarget;
        DisplayInfoCallback(AutomationNetworkTypeTriggerMonitor m, AutomationTriggerMonitor.Listener t) {
            mMonitor = m;
            mTarget = t;
        }
        @Override public void onDisplayInfoChanged(TelephonyDisplayInfo info) {
            mMonitor.onInfo(info, mTarget);
        }
    }

    @Override
    public void start(Context context, Handler handler, AutomationTriggerMonitor.Listener listener) {
        mContext = context;
        mTelephony = context.getSystemService(TelephonyManager.class);
        mLast = -1;
        if (mTelephony == null) return;
        mCallback = new DisplayInfoCallback(this, listener);
        try {
            mTelephony.registerTelephonyCallback(handler::post, mCallback);
        } catch (SecurityException | IllegalStateException e) {
            mCallback = null;
        }
    }

    private void onInfo(TelephonyDisplayInfo info, AutomationTriggerMonitor.Listener listener) {
        int gen = generationOf(info);
        if (mLast == -1) {      // the first report is the current state, not a change
            mLast = gen;
            return;
        }
        if (gen == mLast) return;
        Bundle e = new Bundle();
        e.putInt("network", gen);
        e.putInt("previous", mLast);
        mLast = gen;
        listener.onTriggered(getType(), e);
    }

    static int generationOf(TelephonyDisplayInfo info) {
        final int override = info.getOverrideNetworkType();
        if (override == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA
                || override == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED) {
            return GEN_5G;
        }
        switch (info.getNetworkType()) {
            case TelephonyManager.NETWORK_TYPE_NR:
                return GEN_5G;
            case TelephonyManager.NETWORK_TYPE_LTE:
            case TelephonyManager.NETWORK_TYPE_IWLAN:
                return GEN_4G;
            case TelephonyManager.NETWORK_TYPE_UMTS:
            case TelephonyManager.NETWORK_TYPE_EVDO_0:
            case TelephonyManager.NETWORK_TYPE_EVDO_A:
            case TelephonyManager.NETWORK_TYPE_EVDO_B:
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_HSUPA:
            case TelephonyManager.NETWORK_TYPE_HSPA:
            case TelephonyManager.NETWORK_TYPE_HSPAP:
            case TelephonyManager.NETWORK_TYPE_EHRPD:
            case TelephonyManager.NETWORK_TYPE_TD_SCDMA:
                return GEN_3G;
            case TelephonyManager.NETWORK_TYPE_GPRS:
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_CDMA:
            case TelephonyManager.NETWORK_TYPE_1xRTT:
            case TelephonyManager.NETWORK_TYPE_GSM:
            case TelephonyManager.NETWORK_TYPE_IDEN:
                return GEN_2G;
            default:
                return GEN_NONE;
        }
    }

    @Override
    public void stop() {
        if (mCallback != null && mTelephony != null) {
            mTelephony.unregisterTelephonyCallback(mCallback);
        }
        mCallback = null;
    }

    @Override
    public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int wanted = AutomationParams.getInt(spec.params, "network", GEN_5G);
        int ev = AutomationParams.getInt(spec.params, "event", 0);
        int now = event.getInt("network");
        int prev = event.getInt("previous");
        return ev == 0 ? now == wanted : prev == wanted;
    }
}
