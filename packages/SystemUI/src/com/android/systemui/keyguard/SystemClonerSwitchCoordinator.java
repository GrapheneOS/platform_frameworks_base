/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.keyguard;

import android.os.SystemClock;
import android.os.UserHandle;

/**
 * In-memory, one-shot handoff inside SystemUI signaling that a System Cloner space switch was
 * already authenticated on the lock screen (by credential or AFU fingerprint), so Keyguard can
 * unlock the target space immediately once user switching finishes.
 */
public final class SystemClonerSwitchCoordinator {
    private static final long TTL_MS = 15_000L;

    private static final Object LOCK = new Object();
    private static int sTargetUserId = UserHandle.USER_NULL;
    private static long sExpiresAtMs = 0L;

    private SystemClonerSwitchCoordinator() {}

    /** Marks [targetUserId] as already authenticated for the imminent space switch. */
    public static void markPendingUnlock(int targetUserId) {
        if (targetUserId < 0) {
            return;
        }
        synchronized (LOCK) {
            sTargetUserId = targetUserId;
            sExpiresAtMs = SystemClock.elapsedRealtime() + TTL_MS;
        }
    }

    /** Returns true if [userId] has a fresh pending authenticated unlock, without consuming it. */
    public static boolean hasPendingUnlock(int userId) {
        synchronized (LOCK) {
            return userId >= 0 && userId == sTargetUserId
                    && SystemClock.elapsedRealtime() <= sExpiresAtMs;
        }
    }

    /** Consumes and returns true once if [userId] matches a fresh authenticated space switch. */
    public static boolean consumePendingUnlock(int userId) {
        synchronized (LOCK) {
            if (userId >= 0 && userId == sTargetUserId
                    && SystemClock.elapsedRealtime() <= sExpiresAtMs) {
                sTargetUserId = UserHandle.USER_NULL;
                sExpiresAtMs = 0L;
                return true;
            }
            return false;
        }
    }
}
