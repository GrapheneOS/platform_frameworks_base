package com.android.server.locksettings;

import static com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED;
import static com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT;
import static com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_OK;
import static com.android.internal.widget.LockPatternUtils.BIOMETRIC_SECOND_FACTOR_PIN_WRONG;
import static com.android.internal.widget.LockPatternUtils.PIN_LENGTH_UNAVAILABLE;
import static com.android.internal.widget.LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_LOCKOUT;
import static com.android.internal.widget.LockPatternUtils.USER_FRP;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.os.Parcel;
import android.os.RemoteException;
import android.platform.test.annotations.Presubmit;
import android.service.gatekeeper.GateKeeperResponse;
import android.service.gatekeeper.IGateKeeperService;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.internal.widget.LockscreenCredential;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.time.Duration;

/** atest FrameworksServicesTests:BiometricSecondFactorTests */
@SmallTest
@Presubmit
@RunWith(AndroidJUnit4.class)
public class BiometricSecondFactorTests extends BaseLockSettingsServiceTests {
    private static final int USER_ID = PRIMARY_USER_ID;
    private static final byte[] AUTH_TOKEN = new byte[] {1, 2, 3};
    private static final Duration START_TIME = Duration.ofHours(1);

    private final LockscreenCredential mPrimary = newPin("1234");
    private final LockscreenCredential mPin = newPin("5678");
    private final LockscreenCredential mWrongPin = newPin("8765");

    private DuressPasswordHelper mDuressPasswordHelper;

    @Before
    public void setUp() throws RemoteException {
        mDuressPasswordHelper = mInjector.getDuressPasswordHelper();
        mService.initializeSyntheticPassword(PRIMARY_USER_ID);
        mService.initializeSyntheticPassword(MANAGED_PROFILE_USER_ID);
        mService.initializeSyntheticPassword(SECONDARY_USER_ID);
        assertTrue(mService.setLockCredential(mPrimary, nonePassword(), USER_ID));
        // Held back auth tokens are only released while biometric unlock is allowed.
        when(mStrongAuthTracker.isBiometricAllowedForUser(anyBoolean(), anyInt())).thenReturn(true);
        mInjector.setTimeSinceBoot(START_TIME);
    }

    @Test
    public void setPin_enablesSecondFactor() throws RemoteException {
        assertFalse(mService.isBiometricSecondFactorEnabled(USER_ID));

        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mService.isBiometricSecondFactorEnabled(USER_ID));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(mWrongPin));
        assertNotEquals(0, mGateKeeperService.getSecureUserId(fakeUserId()));
        // The primary credential is unaffected.
        assertTrue(mService.verifyCredential(mPrimary, USER_ID, 0).isMatched());
        assertFalse(mService.verifyCredential(mPin, USER_ID, 0).isMatched());
    }

    @Test
    public void setPin_wrongPrimaryCredential_fails() {
        assertFalse(mService.setBiometricSecondFactorPin(mPin, mWrongPin, false, USER_ID));
        assertFalse(mService.isBiometricSecondFactorEnabled(USER_ID));
    }

    @Test
    public void setPin_withoutPrimaryCredential_fails() {
        assertFalse(mService.setBiometricSecondFactorPin(mPin, nonePassword(), false,
                SECONDARY_USER_ID));
        assertFalse(mService.isBiometricSecondFactorEnabled(SECONDARY_USER_ID));
    }

    @Test(expected = IllegalArgumentException.class)
    public void setPin_password_throws() {
        mService.setBiometricSecondFactorPin(newPassword("password"), mPrimary, false, USER_ID);
    }

    @Test(expected = IllegalArgumentException.class)
    public void setPin_tooShort_throws() {
        mService.setBiometricSecondFactorPin(newPin("123"), mPrimary, false, USER_ID);
    }

    @Test
    public void setPin_profileOrSpecialUser_unsupported() throws RemoteException {
        assertFalse(mService.setBiometricSecondFactorPin(mPin, mPrimary, false,
                MANAGED_PROFILE_USER_ID));
        assertFalse(mService.isBiometricSecondFactorEnabled(MANAGED_PROFILE_USER_ID));
        assertFalse(mService.isBiometricSecondFactorEnabled(USER_FRP));
    }

    @Test
    public void changePin_replacesOldPin() {
        final LockscreenCredential newPin = newPin("4321");
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mService.setBiometricSecondFactorPin(newPin, mPrimary, false, USER_ID));

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(newPin));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(mPin));
    }

    @Test
    public void removePin_disablesSecondFactor() throws RemoteException {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mService.setBiometricSecondFactorPin(nonePassword(), mPrimary, false, USER_ID));

        assertFalse(mService.isBiometricSecondFactorEnabled(USER_ID));
        assertEquals(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED, check(mPin));
        assertEquals(0, mGateKeeperService.getSecureUserId(fakeUserId()));
    }

    @Test
    public void removePin_requiresPrimaryCredential() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertFalse(mService.setBiometricSecondFactorPin(nonePassword(), mWrongPin, false,
                USER_ID));

        assertTrue(mService.isBiometricSecondFactorEnabled(USER_ID));
    }

    @Test
    public void removePrimaryCredential_removesPin() throws RemoteException {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mService.setLockCredential(nonePassword(), mPrimary, USER_ID));

        assertFalse(mService.isBiometricSecondFactorEnabled(USER_ID));
        assertEquals(0, mGateKeeperService.getSecureUserId(fakeUserId()));
    }

    @Test
    public void changePrimaryCredential_keepsPin() throws RemoteException {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mService.setLockCredential(newPassword("password"), mPrimary, USER_ID));

        assertTrue(mService.isBiometricSecondFactorEnabled(USER_ID));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
    }

    @Test
    public void pinLength_onlyStoredForAutoConfirm() {
        final LockscreenCredential longPin = newPin("123456");
        assertTrue(mService.setBiometricSecondFactorPin(longPin, mPrimary, false, USER_ID));
        assertEquals(PIN_LENGTH_UNAVAILABLE, mService.getBiometricSecondFactorPinLength(USER_ID));

        assertTrue(mService.setBiometricSecondFactorPin(longPin, mPrimary, true, USER_ID));
        assertEquals(6, mService.getBiometricSecondFactorPinLength(USER_ID));

        // Too short to be auto-confirmed.
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, true, USER_ID));
        assertEquals(PIN_LENGTH_UNAVAILABLE, mService.getBiometricSecondFactorPinLength(USER_ID));
    }

    @Test
    public void failedAttempts_countedUntilSuccess() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        assertEquals(0, failedAttempts());

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(mWrongPin));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(newPin("1111")));
        assertEquals(2, failedAttempts());

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
        assertEquals(0, failedAttempts());
    }

    @Test
    public void check_withoutSecondFactor_matchExpired() {
        assertEquals(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED, check(mPin));

        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), eq(mPin));
    }

    @Test
    public void check_withoutFingerprintMatch_wrongPin_countedAndDuressChecked() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG,
                mService.checkBiometricSecondFactorPin(mWrongPin, USER_ID));

        assertEquals(1, failedAttempts());
        verify(mDuressPasswordHelper).onVerifyCredentialResult(null, mWrongPin);
    }

    @Test
    public void check_withoutFingerprintMatch_correctPin_matchExpired() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertEquals(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED,
                mService.checkBiometricSecondFactorPin(mPin, USER_ID));

        verify(mInjector.getKeyStoreAuthorization(), never()).addAuthToken(any(byte[].class));
        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), eq(mPin));
    }

    @Test
    public void check_withoutFingerprintMatch_lockout_requiresStrongAuth() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        reset(mStrongAuth);

        for (int i = 1; i < 5; i++) {
            assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG,
                    mService.checkBiometricSecondFactorPin(newPin("000" + i), USER_ID));
        }
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT,
                mService.checkBiometricSecondFactorPin(newPin("0005"), USER_ID));

        assertEquals(5, failedAttempts());
        verify(mStrongAuth).requireStrongAuth(STRONG_AUTH_REQUIRED_AFTER_LOCKOUT, USER_ID);
    }

    @Test
    public void check_expiredFingerprintMatch_wrongPin_countedAndDuressChecked() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        holdBackAuthToken();
        expireFingerprintMatch();

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG,
                mService.checkBiometricSecondFactorPin(mWrongPin, USER_ID));

        assertEquals(1, failedAttempts());
        verify(mDuressPasswordHelper).onVerifyCredentialResult(null, mWrongPin);
        assertFalse(hasPendingAuthToken());
        // A new fingerprint match can be completed.
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
    }

    @Test
    public void check_expiredFingerprintMatch_correctPin_matchExpired() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        holdBackAuthToken();
        expireFingerprintMatch();

        assertEquals(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED,
                mService.checkBiometricSecondFactorPin(mPin, USER_ID));

        verify(mInjector.getKeyStoreAuthorization(), never()).addAuthToken(any(byte[].class));
        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), eq(mPin));
        assertFalse(hasPendingAuthToken());
        // A new fingerprint match can be completed.
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
    }

    @Test
    public void check_recentFingerprintMatch_completesMatch() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        holdBackAuthToken();
        mInjector.setTimeSinceBoot(
                START_TIME.plus(BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE));

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK,
                mService.checkBiometricSecondFactorPin(mPin, USER_ID));
    }

    @Test
    public void check_biometricUnlockNotAllowed_matchExpired() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        holdBackAuthToken();
        // E.g. lockdown while the PIN was being entered.
        when(mStrongAuthTracker.isBiometricAllowedForUser(anyBoolean(), anyInt()))
                .thenReturn(false);

        assertEquals(BIOMETRIC_SECOND_FACTOR_MATCH_EXPIRED,
                mService.checkBiometricSecondFactorPin(mPin, USER_ID));

        verify(mInjector.getKeyStoreAuthorization(), never()).addAuthToken(any(byte[].class));
        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), eq(mPin));
        assertFalse(hasPendingAuthToken());
    }

    @Test
    public void check_correctPin_notDuressChecked() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));

        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), eq(mPin));
    }

    @Test
    public void check_wrongPin_duressChecked() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(mWrongPin));

        verify(mDuressPasswordHelper).onVerifyCredentialResult(null, mWrongPin);
    }

    @Test
    public void check_lockedOut_duressChecked() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        for (int i = 1; i < 5; i++) {
            assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(newPin("000" + i)));
        }

        // The attempt that starts the lockout.
        final LockscreenCredential lastPin = newPin("0005");
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(lastPin));
        verify(mDuressPasswordHelper).onVerifyCredentialResult(null, lastPin);

        // An attempt during the lockout isn't evaluated, but it's still checked against the
        // duress PIN.
        final LockscreenCredential rateLimitedPin = newPin("0006");
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(rateLimitedPin));
        verify(mDuressPasswordHelper).onVerifyCredentialResult(null, rateLimitedPin);
        assertEquals(5, failedAttempts());
    }

    @Test
    public void lockout_requiresStrongAuth() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        reset(mStrongAuth);

        // The software rate-limiter allows 5 failures before the first timeout.
        for (int i = 1; i < 5; i++) {
            assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(newPin("000" + i)));
        }
        verify(mStrongAuth, never()).requireStrongAuth(anyInt(), anyInt());

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(newPin("0005")));
        verify(mStrongAuth).requireStrongAuth(STRONG_AUTH_REQUIRED_AFTER_LOCKOUT, USER_ID);

        // Even the correct mPin is rejected during the lockout, which requires strong auth again.
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(mPin));
        verify(mStrongAuth, times(2)).requireStrongAuth(STRONG_AUTH_REQUIRED_AFTER_LOCKOUT,
                USER_ID);
    }

    @Test
    public void primaryCredential_verified_endsLockout() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        lockOutPin();
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(mPin));

        assertTrue(mService.verifyCredential(mPrimary, USER_ID, 0).isMatched());

        assertEquals(0, failedAttempts());
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
    }

    @Test
    public void primaryCredential_checked_endsLockout() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        lockOutPin();

        assertTrue(mService.checkCredential(mPrimary, USER_ID, null).isMatched());

        assertEquals(0, failedAttempts());
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));
    }

    @Test
    public void primaryCredential_wrong_keepsLockout() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        lockOutPin();

        assertFalse(mService.verifyCredential(mWrongPin, USER_ID, 0).isMatched());

        assertEquals(5, failedAttempts());
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(mPin));
    }

    @Test
    public void primaryCredential_ofOtherUser_keepsLockout() throws RemoteException {
        final LockscreenCredential otherPrimary = newPin("4321");
        assertTrue(mService.setLockCredential(otherPrimary, nonePassword(), SECONDARY_USER_ID));
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        lockOutPin();

        assertTrue(mService.verifyCredential(otherPrimary, SECONDARY_USER_ID, 0).isMatched());

        assertEquals(5, failedAttempts());
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(mPin));
    }

    @Test
    public void primaryCredential_verified_gatekeeperTimeout_staysLockedOut()
            throws RemoteException {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        lockOutPin();
        assertTrue(mService.verifyCredential(mPrimary, USER_ID, 0).isMatched());
        // Gatekeeper's failure record of the PIN isn't reset by the primary credential.
        final IGateKeeperService gatekeeper = mock(IGateKeeperService.class);
        when(gatekeeper.verifyChallenge(eq(fakeUserId()), anyLong(), any(), any()))
                .thenReturn(newGateKeeperRetryResponse(30_000));
        mService.mGateKeeperService = gatekeeper;
        reset(mStrongAuth);

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(mPin));

        verify(mStrongAuth).requireStrongAuth(STRONG_AUTH_REQUIRED_AFTER_LOCKOUT, USER_ID);
        // The software rate-limiter counts the timeout as a failure.
        assertEquals(1, failedAttempts());
    }

    @Test
    public void check_reEnrolledPinNotSaved_completesFingerprintMatch() throws RemoteException {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        final IGateKeeperService gatekeeper = mock(IGateKeeperService.class);
        when(gatekeeper.verifyChallenge(eq(fakeUserId()), anyLong(), any(), any()))
                .thenReturn(GateKeeperResponse.createOkResponse(new byte[0],
                        true /* shouldReEnroll */));
        when(gatekeeper.enroll(eq(fakeUserId()), any(), any(), any()))
                .thenReturn(GateKeeperResponse.createOkResponse(new byte[] {1}, false));
        mService.mGateKeeperService = gatekeeper;
        mStorage.injectWriteSpStateException(new IOException("test"),
                SyntheticPasswordManager.PASSWORD_DATA_NAME);

        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_OK, check(mPin));

        assertFalse(mStorage.isInjectedExceptionPending());
        verify(mInjector.getKeyStoreAuthorization()).addAuthToken(any(byte[].class));
        verify(mDuressPasswordHelper, never()).onVerifyCredentialResult(any(), any());
        assertEquals(0, failedAttempts());
    }

    @Test
    public void check_doesNotNotifyLockSettingsStateListeners() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        final LockSettingsStateListener listener = mock(LockSettingsStateListener.class);
        mLocalService.registerLockSettingsStateListener(listener);

        check(mPin);
        check(mWrongPin);

        verifyNoMoreInteractions(listener);
    }

    @Test
    public void holdBackAuthToken_withoutSecondFactor_notHeldBack() {
        assertFalse(mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN,
                true, true));
        assertFalse(hasPendingAuthToken());
    }

    @Test
    public void holdBackAuthToken_fingerprint_releasedByCorrectPin() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN,
                true, true));
        assertTrue(hasPendingAuthToken());

        mService.checkBiometricSecondFactorPin(mWrongPin, USER_ID);
        assertTrue(hasPendingAuthToken());
        verify(mInjector.getKeyStoreAuthorization(), never()).addAuthToken(any(byte[].class));

        mService.checkBiometricSecondFactorPin(mPin, USER_ID);
        assertFalse(hasPendingAuthToken());
        verify(mInjector.getKeyStoreAuthorization()).addAuthToken(any(byte[].class));
    }

    @Test
    public void holdBackAuthToken_otherBiometric_dropped() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));

        assertTrue(mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN,
                false, true));

        assertFalse(hasPendingAuthToken());
    }

    @Test
    public void clearPendingAuthTokens_dropsHeldBackToken() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN, true, true);

        mService.clearBiometricSecondFactorPendingAuthTokens();

        assertFalse(hasPendingAuthToken());
    }

    @Test
    public void removePin_dropsHeldBackToken() {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN, true, true);

        assertTrue(mService.setBiometricSecondFactorPin(nonePassword(), mPrimary, false, USER_ID));

        assertFalse(hasPendingAuthToken());
    }

    @Test
    public void removeUser_destroysPin() throws Exception {
        assertTrue(mService.setBiometricSecondFactorPin(mPin, mPrimary, false, USER_ID));
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(mWrongPin));
        final long id = mStorage.getLong(PIN_ID_KEY, 0, USER_ID);
        assertTrue(mSpManager.hasPasswordData(id, USER_ID));
        assertNotNull(mStorage.readSyntheticPasswordState(USER_ID, id,
                SyntheticPasswordManager.FAILURE_COUNTER_NAME));

        mSpManager.removeUser(mGateKeeperService, USER_ID);

        assertNoProtectorState(id, USER_ID);
    }

    private static final String PIN_ID_KEY = "sp-handle-secondary";
    private static final String SECDISCARDABLE_NAME = "secdis";

    private void assertNoProtectorState(long id, int userId) throws Exception {
        assertFalse(mSpManager.protectorExists(id, userId));
        assertFalse(hasProtectorKey(id));
        assertNull(mStorage.readSyntheticPasswordState(userId, id, SECDISCARDABLE_NAME));
        assertFalse(mSpManager.hasPasswordData(id, userId));
        assertFalse(mSpManager.hasPasswordMetrics(id, userId));
        assertNull(mStorage.readSyntheticPasswordState(userId, id,
                SyntheticPasswordManager.FAILURE_COUNTER_NAME));
    }

    private boolean hasProtectorKey(long id) throws Exception {
        return mKeyStoreRule.getKeyStore().containsAlias(
                "synthetic_password_" + Long.toHexString(id));
    }


    /** Checks the PIN for a new fingerprint match, like the keyguard does. */
    private int check(LockscreenCredential pin) {
        holdBackAuthToken();
        return mService.checkBiometricSecondFactorPin(pin, USER_ID);
    }

    private void holdBackAuthToken() {
        mLocalService.holdBackAuthTokenForBiometricSecondFactor(USER_ID, AUTH_TOKEN, true, true);
    }

    /** Locks out the biometric second factor PIN with wrong attempts. */
    private void lockOutPin() {
        // The software rate-limiter allows 5 failures before the first timeout.
        for (int i = 1; i < 5; i++) {
            assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_WRONG, check(newPin("000" + i)));
        }
        assertEquals(BIOMETRIC_SECOND_FACTOR_PIN_LOCKED_OUT, check(newPin("0005")));
        assertEquals(5, failedAttempts());
    }

    /** The failures of the PIN that the software rate-limiter has counted and persisted. */
    private int failedAttempts() {
        return mSpManager.readFailureCounter(
                new LskfIdentifier(USER_ID, mStorage.getLong(PIN_ID_KEY, 0, USER_ID)));
    }

    /** GateKeeperResponse only creates the response for a timeout from a parcel. */
    private static GateKeeperResponse newGateKeeperRetryResponse(int timeoutMillis) {
        final Parcel parcel = Parcel.obtain();
        try {
            parcel.writeInt(GateKeeperResponse.RESPONSE_RETRY);
            parcel.writeInt(timeoutMillis);
            parcel.setDataPosition(0);
            return GateKeeperResponse.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    /** Lets the pending fingerprint match become too old to be completed. */
    private void expireFingerprintMatch() {
        mInjector.setTimeSinceBoot(START_TIME
                .plus(BiometricSecondFactorAuthTokens.MAX_PENDING_AUTH_TOKEN_AGE).plusMillis(1));
    }

    private boolean hasPendingAuthToken() {
        return mService.mBiometricSecondFactorAuthTokens.hasPendingAuthToken(USER_ID);
    }

    private static int fakeUserId() {
        return SyntheticPasswordManager.fakeUserIdForBiometricSecondFactor(USER_ID);
    }
}
