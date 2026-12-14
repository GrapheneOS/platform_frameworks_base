package com.android.server.locksettings;

import android.annotation.Nullable;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Binder;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Slog;

import com.android.internal.widget.LockscreenCredential;
import com.android.internal.widget.VerifyCredentialResponse;
import com.android.server.LocalServices;
import com.android.server.pm.UserManagerInternal;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_NONE;
import static com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PASSWORD;
import static com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PIN;

public class DuressPasswordHelper {
    static final String TAG = DuressPasswordHelper.class.getSimpleName();

    private final LockSettingsService lockSettingsService;
    private final LockSettingsStorage lockSettingsStorage;
    private final SyntheticPasswordManager spManager;
    private final HandlerThread backgroundThread;

    DuressPasswordHelper(LockSettingsService lockSettingsService,
            LockSettingsStorage lockSettingsStorage, SyntheticPasswordManager spManager) {
        var bgThread = new HandlerThread(UUID.randomUUID().toString());
        bgThread.start();
        this.backgroundThread = bgThread;
        this.lockSettingsService = lockSettingsService;
        this.lockSettingsStorage = lockSettingsStorage;
        this.spManager = spManager;
    }

    protected void onVerifyCredentialResult(@Nullable VerifyCredentialResponse res, @Nullable LockscreenCredential credential) {
        if (res != null && res.isMatched()) {
            return;
        }

        if (credential == null) {
            return;
        }

        // original credential is zeroized after this method returns
        LockscreenCredential credentialCopy = credential.duplicate();

        // credential verification is slow, don't block the current (usually binder) thread
        backgroundThread.getThreadHandler().post(() -> {
            final boolean isDuressCredential;
            final int deleteTargetUserId;
            try {
                isDuressCredential = isDuressCredential(credentialCopy);
                deleteTargetUserId = isDuressCredential
                        ? UserHandle.USER_NULL
                        : findMatchingUserDeleteTarget(credentialCopy);
            } finally {
                // invalid credential might be similar to the actual credential
                credentialCopy.zeroize();
            }
            if (isDuressCredential) {
                DuressWipe.run(lockSettingsService.getContext());
            } else if (deleteTargetUserId > UserHandle.USER_SYSTEM) {
                deleteTargetUser(deleteTargetUserId);
            }
        });
    }

    private void checkOwnerCredential(LockscreenCredential ownerCredential) {
        int userId = UserHandle.USER_SYSTEM;

        if (lockSettingsService.getCredentialType(userId) == CREDENTIAL_TYPE_NONE) {
            if (!ownerCredential.isNone()) {
                throw new IllegalArgumentException("!ownerCredential.isNone()");
            }
        } else {
            VerifyCredentialResponse response = lockSettingsService.checkCredential(ownerCredential,
                    userId, null);

            if (!response.isMatched()) {
                throw new SecurityException("owner credential verification failed; " + response);
            }
        }
    }

    protected void setDuressCredentials(LockscreenCredential ownerCredential,
                                 LockscreenCredential pin, LockscreenCredential password) {
        Objects.requireNonNull(ownerCredential, "ownerCredential");
        Objects.requireNonNull(pin, "pin");
        Objects.requireNonNull(password, "password");

        checkOwnerCredential(ownerCredential);

        if (pin.isNone() && password.isNone()) {
            // exception handling is delegated to the caller
            DuressCredentials.delete(lockSettingsStorage);
            Slog.d(TAG, "deleted duress credentials");
            return;
        }

        DuressCredential.validate(pin, CREDENTIAL_TYPE_PIN);
        DuressCredential.validate(password, CREDENTIAL_TYPE_PASSWORD);

        // exception handling is delegated to the caller
        DuressCredentials.create(spManager, pin, password).save(lockSettingsStorage);
    }

    protected boolean hasDuressCredentials(LockscreenCredential ownerCredential) {
        checkOwnerCredential(ownerCredential);
        return DuressCredentials.maybeGet(lockSettingsStorage) != null;
    }

    protected void setUserDeleteCredential(int targetUserId, LockscreenCredential credential) {
        Objects.requireNonNull(credential, "credential");
        if (targetUserId <= UserHandle.USER_SYSTEM) {
            throw new IllegalArgumentException("Cannot set delete credential for system user");
        }
        if (credential.isNone()) {
            UserDuressCredentials.delete(lockSettingsStorage, targetUserId);
            Slog.d(TAG, "deleted user delete credential for user " + targetUserId);
            return;
        }
        int type = credential.getType();
        if (type != CREDENTIAL_TYPE_PIN && type != CREDENTIAL_TYPE_PASSWORD) {
            throw new IllegalArgumentException("Unsupported credential type: " + type);
        }
        DuressCredential.validate(credential, type);
        UserDuressCredentials.save(lockSettingsStorage, targetUserId,
                DuressCredential.create(credential, spManager));
    }

    protected boolean hasUserDeleteCredential(int targetUserId) {
        if (targetUserId <= UserHandle.USER_SYSTEM) {
            return false;
        }
        return UserDuressCredentials.has(lockSettingsStorage, targetUserId);
    }

    protected void clearUserDeleteCredential(int targetUserId) {
        if (targetUserId > UserHandle.USER_SYSTEM) {
            UserDuressCredentials.delete(lockSettingsStorage, targetUserId);
        }
    }

    private int findMatchingUserDeleteTarget(LockscreenCredential credential) {
        int credentialType = credential.getType();
        if (credentialType != CREDENTIAL_TYPE_PIN && credentialType != CREDENTIAL_TYPE_PASSWORD) {
            return UserHandle.USER_NULL;
        }
        List<Integer> userIds = UserDuressCredentials.getConfiguredUserIds(lockSettingsStorage);
        for (int targetUserId : userIds) {
            DuressCredential dc = UserDuressCredentials.maybeGet(lockSettingsStorage, targetUserId);
            if (dc != null && UserDuressCredentials.verifyWithNumericConversion(
                    spManager, dc, credential)) {
                return targetUserId;
            }
        }
        return UserHandle.USER_NULL;
    }

    private void deleteTargetUser(int targetUserId) {
        Slog.w(TAG, "Lockscreen delete credential matched for user " + targetUserId
                + "; deleting user");
        final long ident = Binder.clearCallingIdentity();
        try {
            UserDuressCredentials.delete(lockSettingsStorage, targetUserId);
            final Context ctx = lockSettingsService.getContext();
            final int cloneId = Settings.Global.getInt(ctx.getContentResolver(),
                    "system_clone_user_id", UserHandle.USER_NULL);
            if (cloneId == targetUserId) {
                Settings.Global.putInt(ctx.getContentResolver(),
                        "system_clone_user_id", UserHandle.USER_NULL);
            }
            if (ActivityManager.getCurrentUser() == targetUserId) {
                try {
                    ActivityManager.getService().switchUser(UserHandle.USER_SYSTEM);
                } catch (Exception e) {
                    Slog.w(TAG, "Failed to switch away from deleted user " + targetUserId, e);
                }
            }
            UserManagerInternal umi = LocalServices.getService(UserManagerInternal.class);
            if (umi != null) {
                boolean ok = umi.removeUserEvenWhenDisallowed(targetUserId);
                Slog.w(TAG, "removeUserEvenWhenDisallowed(" + targetUserId + ") -> " + ok);
            }
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private boolean isDuressCredential(LockscreenCredential credential) {
        int credentialType = credential.getType();
        switch (credentialType) {
            case CREDENTIAL_TYPE_PIN:
            case CREDENTIAL_TYPE_PASSWORD:
                DuressCredentials dc = DuressCredentials.maybeGet(lockSettingsStorage);
                return dc != null && dc.get(credentialType).verify(spManager, credential);
            default:
                return false;
        }
    }
}
