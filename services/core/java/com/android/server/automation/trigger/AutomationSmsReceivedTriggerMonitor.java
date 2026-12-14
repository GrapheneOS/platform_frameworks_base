package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.text.TextUtils;

import java.util.Locale;

/**
 * Fires when an SMS arrives.
 * Params: "from" optional sender number; "keyword" optional text the message must contain.
 */
public class AutomationSmsReceivedTriggerMonitor extends AutomationBroadcastTriggerMonitor {
    @Override public String getType() { return AutomationTypes.TRIGGER_SMS_RECEIVED; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("SMS received").setCategory("Call & SMS")
                .addContact("from", "From number (empty = anyone)")
                .addString("keyword", "Message contains (optional)")
                .build();
    }

    @Override protected IntentFilter getFilter() {
        return new IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
    }

    @Override protected Bundle toEvent(Context context, Intent intent) {
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0) return null;
        StringBuilder body = new StringBuilder();
        String from = null;
        for (SmsMessage m : parts) {
            if (m == null) continue;
            if (from == null) from = m.getOriginatingAddress();
            if (m.getMessageBody() != null) body.append(m.getMessageBody());
        }
        Bundle e = new Bundle();
        e.putString("number", from);
        e.putString("body", body.toString());
        return e;
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return AutomationCallTriggerMonitor.numberMatches(
                        AutomationParams.getString(spec.params, "from", ""), event.getString("number"))
                && containsKeyword(AutomationParams.getString(spec.params, "keyword", ""),
                        event.getString("body"));
    }

    static boolean containsKeyword(String keyword, String body) {
        if (TextUtils.isEmpty(keyword) || keyword.trim().isEmpty()) return true;
        return body != null && body.toLowerCase(Locale.ROOT)
                .contains(keyword.trim().toLowerCase(Locale.ROOT));
    }
}
