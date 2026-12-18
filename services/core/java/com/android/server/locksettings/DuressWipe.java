package com.android.server.locksettings;

import android.annotation.UptimeMillisLong;
import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import android.telephony.euicc.EuiccCardManager;
import android.util.Slog;

import com.android.internal.R;
import com.android.internal.telephony.euicc.EuiccWipe;
import com.android.server.power.PowerManagerService;
import com.android.server.recoverysystem.RecoverySystemService;
import com.android.server.security.weaver.WeaverConnection;

import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public class DuressWipe {
    static final String TAG = DuressWipe.class.getSimpleName();
    private static final long WEAVER_MAX_WAIT_MS = 20_000;

    // used only for testing, guarded by owner credential
    public static boolean sleep5sBeforePoweroff;

    static void run(Context context) {
        boolean wipeWeaver = context.getResources().getBoolean(
                R.bool.config_duress_wipe_weaver_slots);
        try {
            context.getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).acquire();
        } catch (Throwable e) {
            Slog.e(TAG, "Cannot acquire wake lock for duress wipe", e);
        }

        Slog.d(TAG, "start");

        EuiccWipeThread euiccWipeThread = EuiccWipeThread.start(context);

        Slog.d(TAG, "calling deleteSecrets");
        // deleteSecrets() calls AndroidKeyStoreMaintenance.deleteAllKeys(), which deletes all
        // KeyMint keys, including the storage encryption keys
        WeaverWipe weaverWipe = wipeWeaver ? new WeaverWipe() : null;
        RecoverySystemService.deleteSecrets(weaverWipe == null ? null : weaverWipe::start);
        Slog.d(TAG, "deleteSecrets returned");

        if (weaverWipe != null) {
            weaverWipe.await();
        }

        euiccWipeThread.await(3000);
        Slog.d(TAG, "finished waiting for euiccWipeThread");

        if (sleep5sBeforePoweroff) {
            SystemClock.sleep(5000);
        }

        PowerManagerService.lowLevelShutdown(null);
    }

    private static final class WeaverWipe {
        private final FutureTask<Boolean> task;
        private long start;

        WeaverWipe() {
            task = new FutureTask<>(() -> wipeWeaverSlots());
        }

        void start() {
            start = SystemClock.uptimeMillis();
            try {
                new Thread(task, "WeaverWipe").start();
            } catch (Throwable e) {
                task.cancel(false);
                throw e;
            }
        }

        void await() {
            long deadline = start + WEAVER_MAX_WAIT_MS;
            long remaining = deadline - SystemClock.uptimeMillis();
            try {
                boolean complete = task.get(Math.max(0, remaining), TimeUnit.MILLISECONDS);
                Slog.i(TAG, complete ? "Weaver wipe complete" : "Weaver wipe incomplete");
            } catch (Throwable e) {
                Slog.e(TAG, "Weaver wipe failed", e);
            }
        }
    }

    static boolean wipeWeaverSlots() {
        WeaverConnection weaver = new WeaverConnection();
        if (!weaver.initialize()
                || weaver.getKeySize() <= 0 || weaver.getValueSize() <= 0) {
            Slog.e(TAG, "Cannot initialize Weaver for wipe");
            return false;
        }

        // The allocation map can be incomplete. Use it only to prioritize active credentials
        // in case power is cut before every slot has been overwritten.
        Set<Integer> usedSlots = weaver.getUsedSlots();
        int slots = weaver.getNumSlots();
        int keySize = weaver.getKeySize();
        int valueSize = weaver.getValueSize();
        int wiped = 0;
        for (int inUse = 1; inUse >= 0; --inUse) {
            for (int slot = 0; slot < slots; ++slot) {
                if (usedSlots.contains(slot) != (inUse == 1)) {
                    continue;
                }

                try {
                    byte[] key = SecureRandomUtils.randomBytes(keySize);
                    byte[] value = SecureRandomUtils.randomBytes(valueSize);
                    weaver.write(slot, key, value);
                    ++wiped;
                } catch (Throwable e) {
                    Slog.e(TAG, "Failed to overwrite Weaver slot " + slot, e);
                }
            }
        }
        Slog.i(TAG, "Overwrote " + wiped + " of " + slots + " Weaver slots");
        return wiped == slots;
    }

    static class EuiccWipeThread extends Thread {
        private final Context context;
        @UptimeMillisLong private long startTime;

        private EuiccWipeThread(Context context) {
            this.context = context;
        }

        static EuiccWipeThread start(Context ctx) {
            var t = new EuiccWipeThread(ctx);
            t.start();
            t.startTime = SystemClock.uptimeMillis();
            return t;
        }

        @Override
        public void run() {
            try {
                EuiccWipe.run(context, EuiccCardManager.RESET_FLAG_IS_FOR_DURESS_WIPE);
            } catch (Throwable e) {
                Slog.e(TAG, "", e);
            }
        }

        void await(long timeoutMs) {
            long remaining = timeoutMs - (SystemClock.uptimeMillis() - startTime);
            if (remaining <= 0) {
                return;
            }
            try {
                join(remaining);
            } catch (InterruptedException e) {
                // should never happen, but don't rethrow it just in case
                Slog.e(TAG, "", e);
            }
        }
    }
}
