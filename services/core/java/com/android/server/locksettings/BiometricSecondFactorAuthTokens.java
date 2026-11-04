package com.android.server.locksettings;

import android.annotation.UserIdInt;
import android.security.KeyStoreAuthorization;
import android.util.SparseArray;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.util.ArrayUtils;
import com.android.internal.widget.LockPatternUtils;
import com.android.server.utils.Slogf;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Hardware auth tokens of keyguard fingerprint matches that are held back until the biometric
 * second factor PIN of the user is verified, so that the fingerprint alone doesn't authorize the
 * use of auth-bound Keystore keys. There's at most one pending token per user.
 *
 * <p>A token is only released while it's recent. Keystore only unlocks the UnlockedDeviceRequired
 * keys of a user with a fingerprint auth token that's at most 15 seconds old, measured from the
 * fingerprint match (BIOMETRIC_AUTH_TIMEOUT_S in keystore2), so an older token would unlock the
 * device without those keys. The fingerprint match has to be repeated instead.
 */
class BiometricSecondFactorAuthTokens {
    private static final String TAG = "BiometricSecondFactor";

    /**
     * How long after it was received a pending token can be released. It's shorter than Keystore's
     * 15 seconds, to leave time for the device unlock that follows.
     */
    @VisibleForTesting
    static final Duration MAX_PENDING_AUTH_TOKEN_AGE =
            Duration.ofMillis(LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_TIMEOUT_MS);

    private record PendingAuthToken(byte[] token, boolean isStrongBiometric,
            Duration receivedTime) {}

    private final KeyStoreAuthorization mKeyStoreAuthorization;
    private final LockPatternUtils.StrongAuthTracker mStrongAuthTracker;
    private final Supplier<Duration> mTimeSinceBoot;

    @GuardedBy("mPendingAuthTokens")
    private final SparseArray<PendingAuthToken> mPendingAuthTokens = new SparseArray<>();

    BiometricSecondFactorAuthTokens(KeyStoreAuthorization keyStoreAuthorization,
            LockPatternUtils.StrongAuthTracker strongAuthTracker,
            Supplier<Duration> timeSinceBoot) {
        mKeyStoreAuthorization = keyStoreAuthorization;
        mStrongAuthTracker = strongAuthTracker;
        mTimeSinceBoot = timeSinceBoot;
    }

    /** Holds back the auth token of a fingerprint match, replacing the pending one. */
    void holdBack(@UserIdInt int userId, byte[] authToken, boolean isStrongBiometric) {
        final PendingAuthToken old;
        synchronized (mPendingAuthTokens) {
            old = mPendingAuthTokens.removeReturnOld(userId);
            mPendingAuthTokens.put(userId,
                    new PendingAuthToken(authToken.clone(), isStrongBiometric,
                            mTimeSinceBoot.get()));
        }
        if (old != null) {
            ArrayUtils.zeroize(old.token());
        }
        Slogf.i(TAG, "Holding back fingerprint auth token of user %d until the biometric second "
                + "factor PIN is verified", userId);
    }

    /**
     * Whether the user has a pending auth token that's recent enough to be released. An expired
     * token is dropped.
     */
    boolean hasPendingAuthToken(@UserIdInt int userId) {
        final PendingAuthToken expired;
        synchronized (mPendingAuthTokens) {
            final PendingAuthToken pending = mPendingAuthTokens.get(userId);
            if (pending == null) {
                return false;
            }
            if (!isExpired(pending)) {
                return true;
            }
            expired = mPendingAuthTokens.removeReturnOld(userId);
        }
        ArrayUtils.zeroize(expired.token());
        Slogf.i(TAG, "Dropped expired fingerprint auth token of user %d", userId);
        return false;
    }

    /**
     * Adds the pending auth token of the user to Keystore after the biometric second factor PIN
     * was verified.
     *
     * @return false if the fingerprint match can't be completed: there's no pending token, it
     *     expired, or biometric unlock isn't allowed anymore, e.g. because of lockdown
     */
    boolean release(@UserIdInt int userId) {
        final PendingAuthToken pending;
        synchronized (mPendingAuthTokens) {
            pending = mPendingAuthTokens.removeReturnOld(userId);
        }
        if (pending == null) {
            Slogf.w(TAG, "No pending fingerprint auth token of user %d", userId);
            return false;
        }
        try {
            if (isExpired(pending)) {
                Slogf.w(TAG, "Dropping expired fingerprint auth token of user %d", userId);
                return false;
            }
            if (!mStrongAuthTracker.isBiometricAllowedForUser(pending.isStrongBiometric(),
                    userId)) {
                Slogf.w(TAG, "Dropping pending fingerprint auth token of user %d: biometric "
                        + "unlock isn't allowed", userId);
                return false;
            }
            final int result = mKeyStoreAuthorization.addAuthToken(pending.token());
            if (result != 0) {
                // Like for a match without a second factor, see AuthenticationClient, this
                // doesn't fail the authentication.
                Slogf.e(TAG, "Failed to add pending fingerprint auth token of user %d: %d",
                        userId, result);
            }
            return true;
        } finally {
            ArrayUtils.zeroize(pending.token());
        }
    }

    private boolean isExpired(PendingAuthToken pending) {
        return mTimeSinceBoot.get().minus(pending.receivedTime())
                .compareTo(MAX_PENDING_AUTH_TOKEN_AGE) > 0;
    }

    /** Drops the pending auth token of the user. */
    void drop(@UserIdInt int userId) {
        final PendingAuthToken pending;
        synchronized (mPendingAuthTokens) {
            pending = mPendingAuthTokens.removeReturnOld(userId);
        }
        if (pending != null) {
            ArrayUtils.zeroize(pending.token());
        }
    }

    /** Drops the pending auth tokens of all users. */
    void clear() {
        synchronized (mPendingAuthTokens) {
            for (int i = 0; i < mPendingAuthTokens.size(); i++) {
                ArrayUtils.zeroize(mPendingAuthTokens.valueAt(i).token());
            }
            mPendingAuthTokens.clear();
        }
    }
}
