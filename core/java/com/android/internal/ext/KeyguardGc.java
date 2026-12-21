package com.android.internal.ext;

import android.annotation.Hide;
import android.content.Context;
import android.os.PowerManager;
import android.os.Process;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@Hide
public final class KeyguardGc {
    private static final Executor EXECUTOR = Executors.newSingleThreadExecutor(
            r -> new Thread(r, "KeyguardGc"));

    private KeyguardGc() {}

    public static void schedule(Context context) {
        PowerManager pm = context.getSystemService(PowerManager.class);
        if (pm == null) return; // Mock contexts in tests.

        // wrap() acquires immediately and releases after the second GC.
        PowerManager.WakeLock wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                "KeyguardGc");
        Runnable task = wakeLock.wrap(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            System.gc();
            System.runFinalization();
            System.gc();
        });
        try {
            EXECUTOR.execute(task);
        } catch (RuntimeException | Error e) {
            wakeLock.release();
            throw e;
        }
    }
}
