package com.android.server.automation;

import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** In-memory ring buffer of recent events, shown by `dumpsys automation` and the app history. */
public class AutomationAuditLog {
    private static final int MAX_ENTRIES = 300;

    private static final class Entry {
        final long time;
        final int ruleId;
        final String outcome;
        final String message;
        Entry(long time, int ruleId, String outcome, String message) {
            this.time = time;
            this.ruleId = ruleId;
            this.outcome = outcome;
            this.message = message;
        }
    }

    private final Entry[] mEntries = new Entry[MAX_ENTRIES];
    private int mNext;
    private int mCount;
    private final SimpleDateFormat mFormat = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);

    public synchronized void add(int ruleId, String outcome, String message) {
        mEntries[mNext] = new Entry(System.currentTimeMillis(), ruleId, outcome, message);
        mNext = (mNext + 1) % MAX_ENTRIES;
        if (mCount < MAX_ENTRIES) mCount++;
    }

    private String format(Entry e) {
        return mFormat.format(new Date(e.time)) + "  " + e.outcome
                + (e.message == null || e.message.isEmpty() ? "" : "  " + e.message);
    }

    /** Newest first. */
    public synchronized List<String> getForRule(int ruleId) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i <= mCount; i++) {
            Entry e = mEntries[(mNext - i + MAX_ENTRIES) % MAX_ENTRIES];
            if (e != null && e.ruleId == ruleId) out.add(format(e));
        }
        return out;
    }

    public synchronized void dump(PrintWriter pw) {
        for (int i = mCount; i >= 1; i--) {
            Entry e = mEntries[(mNext - i + MAX_ENTRIES) % MAX_ENTRIES];
            if (e != null) pw.println("  rule#" + e.ruleId + "  " + format(e));
        }
    }
}
