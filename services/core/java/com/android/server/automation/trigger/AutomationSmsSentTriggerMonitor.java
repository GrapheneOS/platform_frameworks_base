package com.android.server.automation.trigger;

import android.app.automation.AutomationParams;
import android.app.automation.AutomationTriggerSpec;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.AutomationTypes;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Telephony;
import android.util.Slog;

/**
 * Fires when an SMS is sent, by watching the SMS provider for new rows in the sent box.
 * Params: "to" optional recipient number; "keyword" optional text the message must contain.
 */
public class AutomationSmsSentTriggerMonitor extends AutomationTriggerMonitor {
    private static final String TAG = "AutomationSmsSent";
    private static final String[] PROJECTION = {
            Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.TYPE,
    };

    private Context mContext;
    private ContentObserver mObserver;
    private long mLastId = -1;

    @Override public String getType() { return AutomationTypes.TRIGGER_SMS_SENT; }

    @Override public AutomationTypeDescriptor getDescriptor() {
        return new AutomationTypeDescriptor.Builder(getType(), AutomationTypeDescriptor.KIND_TRIGGER)
                .setLabel("SMS sent").setCategory("Call & SMS")
                .addContact("to", "To number (empty = anyone)")
                .addString("keyword", "Message contains (optional)")
                .build();
    }

    /** Returns {id, address, body} of the newest sent message, or null. */
    private Object[] newestSent() {
        try (Cursor c = mContext.getContentResolver().query(Telephony.Sms.CONTENT_URI, PROJECTION,
                Telephony.Sms.TYPE + "=" + Telephony.Sms.MESSAGE_TYPE_SENT, null,
                Telephony.Sms._ID + " DESC LIMIT 1")) {
            if (c == null || !c.moveToFirst()) return null;
            return new Object[]{c.getLong(0), c.getString(1), c.getString(2)};
        } catch (RuntimeException e) {
            Slog.w(TAG, "Cannot read SMS provider", e);
            return null;
        }
    }

    @Override
    public void start(Context context, Handler handler, Listener listener) {
        mContext = context;
        Object[] newest = newestSent();
        mLastId = newest == null ? -1 : (Long) newest[0];
        mObserver = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange, Uri uri) {
                Object[] row = newestSent();
                if (row == null || (Long) row[0] <= mLastId) return;
                mLastId = (Long) row[0];
                Bundle e = new Bundle();
                e.putString("number", (String) row[1]);
                e.putString("body", (String) row[2]);
                listener.onTriggered(getType(), e);
            }
        };
        context.getContentResolver().registerContentObserver(
                Telephony.Sms.CONTENT_URI, true, mObserver, UserHandle.USER_ALL);
    }

    @Override
    public void stop() {
        if (mObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserver = null;
        }
    }

    @Override public boolean matches(AutomationTriggerSpec spec, Bundle event) {
        return AutomationCallTriggerMonitor.numberMatches(
                        AutomationParams.getString(spec.params, "to", ""), event.getString("number"))
                && AutomationSmsReceivedTriggerMonitor.containsKeyword(
                        AutomationParams.getString(spec.params, "keyword", ""), event.getString("body"));
    }
}
