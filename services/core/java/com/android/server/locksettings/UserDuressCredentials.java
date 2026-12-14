package com.android.server.locksettings;

import android.annotation.Nullable;
import android.os.UserHandle;

import com.android.internal.widget.LockscreenCredential;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import libcore.util.HexEncoding;

/**
 * Per-user lockscreen delete ("user duress") credential storage in {@link LockSettingsStorage}.
 *
 * Stored under {@link UserHandle#USER_SYSTEM} (DE storage) as a salted scrypt hash via
 * {@link DuressCredential} so it can be verified from any lock screen (owner or secondary user)
 * even before the target user is unlocked, without ever storing plaintext credentials.
 */
class UserDuressCredentials {
    private static final int STORAGE_USER_ID = UserHandle.USER_SYSTEM;
    private static final String KEY_INDEX = "user_duress_delete_ids";
    private static final String KEY_PREFIX = "user_duress_delete_cred_";
    private static final int VERSION = 0;

    static void save(LockSettingsStorage lss, int targetUserId, DuressCredential cred) {
        lss.setString(keyFor(targetUserId), serialize(cred), STORAGE_USER_ID);
        Set<Integer> ids = getConfiguredUserIdsSet(lss);
        ids.add(targetUserId);
        saveIndex(lss, ids);
    }

    @Nullable
    static DuressCredential maybeGet(LockSettingsStorage lss, int targetUserId) {
        String raw = lss.getString(keyFor(targetUserId), null, STORAGE_USER_ID);
        if (raw == null) {
            return null;
        }
        try {
            return deserialize(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static boolean has(LockSettingsStorage lss, int targetUserId) {
        return lss.getString(keyFor(targetUserId), null, STORAGE_USER_ID) != null;
    }

    static void delete(LockSettingsStorage lss, int targetUserId) {
        lss.removeKey(keyFor(targetUserId), STORAGE_USER_ID);
        Set<Integer> ids = getConfiguredUserIdsSet(lss);
        if (ids.remove(targetUserId)) {
            saveIndex(lss, ids);
        }
    }

    static List<Integer> getConfiguredUserIds(LockSettingsStorage lss) {
        return new ArrayList<>(getConfiguredUserIdsSet(lss));
    }

    private static Set<Integer> getConfiguredUserIdsSet(LockSettingsStorage lss) {
        Set<Integer> ids = new LinkedHashSet<>();
        String raw = lss.getString(KEY_INDEX, null, STORAGE_USER_ID);
        if (raw == null || raw.isEmpty()) {
            return ids;
        }
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            try {
                int id = Integer.parseInt(trimmed);
                if (id > UserHandle.USER_SYSTEM) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    private static void saveIndex(LockSettingsStorage lss, Set<Integer> ids) {
        if (ids.isEmpty()) {
            lss.removeKey(KEY_INDEX, STORAGE_USER_ID);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int id : ids) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        lss.setString(KEY_INDEX, sb.toString(), STORAGE_USER_ID);
    }

    private static String keyFor(int targetUserId) {
        return KEY_PREFIX + targetUserId;
    }

    private static String serialize(DuressCredential cred) {
        var bos = new ByteArrayOutputStream(512);
        var s = new DataOutputStream(bos);
        try {
            s.writeByte(VERSION);
            cred.serialize(s);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return HexEncoding.encodeToString(bos.toByteArray());
    }

    private static DuressCredential deserialize(String str) {
        var s = new DataInputStream(new ByteArrayInputStream(HexEncoding.decode(str)));
        try {
            int version = s.readByte();
            if (version > VERSION) {
                throw new IllegalArgumentException(str);
            }
            var cred = DuressCredential.deserialize(s);
            if (s.available() != 0) {
                throw new IllegalArgumentException(str);
            }
            return cred;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean verifyWithNumericConversion(
            SyntheticPasswordManager spm, DuressCredential stored, LockscreenCredential entered) {
        int storedType = stored.getType();
        int enteredType = entered.getType();
        if (storedType == enteredType) {
            return stored.verify(spm, entered);
        }
        // Allow entering a numeric delete PIN on a Password lock screen, or numeric password on PIN
        byte[] raw = entered.getCredential();
        if (raw == null || raw.length < 4) {
            return false;
        }
        LockscreenCredential converted = null;
        try {
            if (storedType == com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PIN
                    && enteredType == com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PASSWORD) {
                char[] chars = new char[raw.length];
                for (int i = 0; i < raw.length; i++) {
                    if (raw[i] < '0' || raw[i] > '9') {
                        java.util.Arrays.fill(chars, '\0');
                        return false;
                    }
                    chars[i] = (char) raw[i];
                }
                converted = LockscreenCredential.createPin(java.nio.CharBuffer.wrap(chars));
                java.util.Arrays.fill(chars, '\0');
            } else if (storedType == com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PASSWORD
                    && enteredType == com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PIN) {
                char[] chars = new char[raw.length];
                for (int i = 0; i < raw.length; i++) {
                    chars[i] = (char) (raw[i] & 0xFF);
                }
                converted = LockscreenCredential.createPassword(java.nio.CharBuffer.wrap(chars));
                java.util.Arrays.fill(chars, '\0');
            } else {
                return false;
            }
            return stored.verify(spm, converted);
        } finally {
            if (converted != null) {
                converted.zeroize();
            }
        }
    }
}
