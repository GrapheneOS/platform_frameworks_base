package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

/**
 * Fires on phone call events.
 * Params: "event" 0 incoming call (ringing), 1 call answered, 2 outgoing call, 3 call ended,
 *         4 call ongoing (answered or placed);
 *         "number" optional phone number to match (empty = any number).
 */
public class AutomationCallTriggerMonitor extends AutomationTriggerMonitor {
    static final int EVENT_INCOMING = 0;
    static final int EVENT_ANSWERED = 1;
    static final int EVENT_OUTGOING = 2;
    static final int EVENT_ENDED = 3;
    /** A call in progress: answered or placed (appended, so saved rules keep their meaning). */
    static final int EVENT_ONGOING = 4;

    // The phone state broadcast is sent more than once per change (with and without the
    // number), so wait briefly and report once with the best number we saw.
    private static final long SETTLE_MS = 500;

    private Context mContext;
    private Handler mHandler;
    private BroadcastReceiver mReceiver;
    private String mState = TelephonyManager.EXTRA_STATE_IDLE;
    private boolean mWasRinging;
    private String mNumber;

    @Override public String getType() { return AutomationTypes.TRIGGER_CALL; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("Phone call").setCategory("Call & SMS")
                .addEnum("event", "When", "Incoming call", "Call answered", "Outgoing call",
                        "Call ended", "Call ongoing")
                .addContact("number", "Phone number (empty = any)")
                .build();
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        mHandler = handler;
        mState = TelephonyManager.EXTRA_STATE_IDLE;
        mReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (Intent.ACTION_NEW_OUTGOING_CALL.equals(intent.getAction())) {
                    String n = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER);
                    if (!TextUtils.isEmpty(n)) mNumber = n;
                    return;
                }
                String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
                String n = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
                if (!TextUtils.isEmpty(n)) mNumber = n;
                if (state == null || state.equals(mState)) return;
                String prev = mState;
                mState = state;
                int event;
                if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
                    mWasRinging = true;
                    event = EVENT_INCOMING;
                } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
                    event = TelephonyManager.EXTRA_STATE_RINGING.equals(prev)
                            ? EVENT_ANSWERED : EVENT_OUTGOING;
                } else {
                    event = EVENT_ENDED;
                }
                mHandler.postDelayed(() -> {
                    Bundle e = new Bundle();
                    e.putInt("event", event);
                    e.putString("number", mNumber);
                    if (event == EVENT_ENDED) {
                        mNumber = null;
                        mWasRinging = false;
                    }
                    listener.onTriggered(getType(), e);
                }, SETTLE_MS);
            }
        };
        IntentFilter f = new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        f.addAction(Intent.ACTION_NEW_OUTGOING_CALL);
        context.registerReceiverForAllUsers(mReceiver, f, null, handler);
    }

    @Override
    public void stop() {
        if (mReceiver != null) {
            mContext.unregisterReceiver(mReceiver);
            mReceiver = null;
        }
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        int want = AutomationParams.getInt(spec.params, "event", EVENT_INCOMING);
        int got = event.getInt("event");
        boolean eventOk = want == EVENT_ONGOING
                ? (got == EVENT_ANSWERED || got == EVENT_OUTGOING)
                : got == want;
        if (!eventOk) return false;
        return numberMatches(AutomationParams.getString(spec.params, "number", ""),
                event.getString("number"));
    }

    /** Empty filter matches anything; otherwise compare as phone numbers. */
    static boolean numberMatches(String filter, String number) {
        if (TextUtils.isEmpty(filter) || filter.trim().isEmpty()) return true;
        if (TextUtils.isEmpty(number)) return false;
        if (PhoneNumberUtils.compare(filter.trim(), number)) return true;
        String a = PhoneNumberUtils.stripSeparators(filter.trim());
        String b = PhoneNumberUtils.stripSeparators(number);
        return a != null && b != null && !a.isEmpty() && (b.endsWith(a) || a.endsWith(b));
    }
}
