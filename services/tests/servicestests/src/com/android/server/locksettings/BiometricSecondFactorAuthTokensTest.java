package com.android.server.locksettings;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.platform.test.annotations.Presubmit;
import android.security.KeyStoreAuthorization;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.internal.widget.LockPatternUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** atest FrameworksServicesTests:BiometricSecondFactorAuthTokensTest */
@SmallTest
@Presubmit
@RunWith(AndroidJUnit4.class)
public class BiometricSecondFactorAuthTokensTest {
    private static final int USER_ID = 10;
    private static final int OTHER_USER_ID = 11;

    private KeyStoreAuthorization mKeyStoreAuthorization;
    private LockPatternUtils.StrongAuthTracker mStrongAuthTracker;
    private BiometricSecondFactorAuthTokens mAuthTokens;
    /** Copies of the tokens added to Keystore, which are zeroized afterwards. */
    private final List<byte[]> mAddedTokens = new ArrayList<>();
    private Duration mTimeSinceBoot = Duration.ofHours(1);

    @Before
    public void setUp() {
        mKeyStoreAuthorization = mock(KeyStoreAuthorization.class);
        mStrongAuthTracker = mock(LockPatternUtils.StrongAuthTracker.class);
        when(mStrongAuthTracker.isBiometricAllowedForUser(anyBoolean(), anyInt()))
                .thenReturn(true);
        when(mKeyStoreAuthorization.addAuthToken(any(byte[].class))).thenAnswer(invocation -> {
            mAddedTokens.add(((byte[]) invocation.getArgument(0)).clone());
            return 0;
        });
        mAuthTokens = new BiometricSecondFactorAuthTokens(mKeyStoreAuthorization,
                mStrongAuthTracker, () -> mTimeSinceBoot);
    }

    @Test
    public void release_addsHeldBackTokenToKeyStore() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);

        assertTrue(mAuthTokens.release(USER_ID));

        assertArrayEquals(new byte[] {1, 2, 3}, captureAddedToken());
        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));
    }

    @Test
    public void release_withoutHeldBackToken_doesNothing() {
        mAuthTokens.holdBack(OTHER_USER_ID, new byte[] {1, 2, 3}, true);

        assertFalse(mAuthTokens.release(USER_ID));

        verify(mKeyStoreAuthorization, never()).addAuthToken(any(byte[].class));
        assertTrue(mAuthTokens.hasPendingAuthToken(OTHER_USER_ID));
    }

    @Test
    public void release_biometricUnlockNotAllowed_dropsToken() {
        when(mStrongAuthTracker.isBiometricAllowedForUser(false, USER_ID)).thenReturn(false);
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, false);

        assertFalse(mAuthTokens.release(USER_ID));

        verify(mStrongAuthTracker).isBiometricAllowedForUser(false, USER_ID);
        verify(mKeyStoreAuthorization, never()).addAuthToken(any(byte[].class));
        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));
    }

    @Test
    public void release_keyStoreError_stillCompletesMatch() {
        when(mKeyStoreAuthorization.addAuthToken(any(byte[].class)))
                .thenReturn(KeyStoreAuthorization.SYSTEM_ERROR);
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);

        assertTrue(mAuthTokens.release(USER_ID));
    }

    @Test
    public void release_recentToken_addsToken() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mTimeSinceBoot = mTimeSinceBoot.plus(
                BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE);

        assertTrue(mAuthTokens.hasPendingAuthToken(USER_ID));
        assertTrue(mAuthTokens.release(USER_ID));

        assertArrayEquals(new byte[] {1, 2, 3}, captureAddedToken());
    }

    @Test
    public void release_expiredToken_dropsToken() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mTimeSinceBoot = mTimeSinceBoot.plus(
                BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE).plusMillis(1);

        assertFalse(mAuthTokens.release(USER_ID));

        verify(mKeyStoreAuthorization, never()).addAuthToken(any(byte[].class));
        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));
    }

    @Test
    public void hasPendingAuthToken_expiredToken_dropsToken() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mTimeSinceBoot = mTimeSinceBoot.plus(
                BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE).plusMillis(1);

        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));

        // Going back in time doesn't revive it.
        mTimeSinceBoot = Duration.ZERO;
        assertFalse(mAuthTokens.release(USER_ID));
    }

    @Test
    public void holdBack_newMatch_restartsExpiry() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mTimeSinceBoot = mTimeSinceBoot.plus(
                BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE);
        mAuthTokens.holdBack(USER_ID, new byte[] {4, 5, 6}, true);
        mTimeSinceBoot = mTimeSinceBoot.plus(
                BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE);

        assertTrue(mAuthTokens.release(USER_ID));

        assertArrayEquals(new byte[] {4, 5, 6}, captureAddedToken());
    }

    @Test
    public void holdBack_replacesPendingToken() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mAuthTokens.holdBack(USER_ID, new byte[] {4, 5, 6}, true);

        assertTrue(mAuthTokens.release(USER_ID));

        assertArrayEquals(new byte[] {4, 5, 6}, captureAddedToken());
    }

    @Test
    public void holdBack_copiesToken() {
        final byte[] token = new byte[] {1, 2, 3};
        mAuthTokens.holdBack(USER_ID, token, true);
        token[0] = 0;

        assertTrue(mAuthTokens.release(USER_ID));

        assertArrayEquals(new byte[] {1, 2, 3}, captureAddedToken());
    }

    @Test
    public void drop_removesTokenOfUser() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mAuthTokens.holdBack(OTHER_USER_ID, new byte[] {4, 5, 6}, true);

        mAuthTokens.drop(USER_ID);

        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));
        assertTrue(mAuthTokens.hasPendingAuthToken(OTHER_USER_ID));
        assertFalse(mAuthTokens.release(USER_ID));
    }

    @Test
    public void clear_removesAllTokens() {
        mAuthTokens.holdBack(USER_ID, new byte[] {1, 2, 3}, true);
        mAuthTokens.holdBack(OTHER_USER_ID, new byte[] {4, 5, 6}, true);

        mAuthTokens.clear();

        assertFalse(mAuthTokens.hasPendingAuthToken(USER_ID));
        assertFalse(mAuthTokens.hasPendingAuthToken(OTHER_USER_ID));
    }

    private byte[] captureAddedToken() {
        assertEquals(1, mAddedTokens.size());
        return mAddedTokens.get(0);
    }
}
