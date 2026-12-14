package android.ext.callscopes;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.content.pm.GosPackageState;
import android.util.Log;

import com.android.internal.util.ArrayUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Serialized form of the list of Call Log Scopes of a package, stored in
 * {@link GosPackageState#callLogScopes}.
 */
@SystemApi
public final class CallLogScopesStorage {
    private static final String TAG = "CallLogScopesStorage";

    private final long[][] idsByType;

    @SuppressLint("MinMaxConstant")
    public static final int MAX_COUNT_PER_PACKAGE = 100;

    private CallLogScopesStorage() {
        this(new long[CallLogScope.TYPE_COUNT][0]);
    }

    private CallLogScopesStorage(long[][] idsByType) {
        this.idsByType = idsByType;
    }

    @NonNull
    public long[] getIds(int type) {
        return idsByType[type];
    }

    public boolean add(int type, long id) {
        if (getCount() >= MAX_COUNT_PER_PACKAGE) {
            return false;
        }

        long[] cur = idsByType[type];
        long[] upd = ArrayUtils.appendLong(cur, id);
        if (cur == upd) {
            return false;
        }
        idsByType[type] = upd;
        return true;
    }

    public boolean remove(int type, long id) {
        long[] cur = idsByType[type];
        long[] upd = ArrayUtils.removeLong(cur, id);
        if (cur == upd) {
            return false;
        }
        idsByType[type] = upd;
        return true;
    }

    public int getCount() {
        int res = 0;
        for (long[] arr : idsByType) {
            res += arr.length;
        }
        return res;
    }

    private static final int VERSION = 0;

    @Nullable
    public byte[] serialize() {
        int count = getCount();
        if (count == 0) {
            return null;
        }

        if (count > MAX_COUNT_PER_PACKAGE) {
            throw new IllegalStateException();
        }

        var bos = new ByteArrayOutputStream(20 + (count * 8));
        var s = new DataOutputStream(bos);

        try {
            s.writeByte(VERSION);

            for (int type = 0; type < CallLogScope.TYPE_COUNT; ++type) {
                long[] ids = idsByType[type];
                int idsLen = ids.length;
                if (idsLen == 0) {
                    continue;
                }
                s.writeByte(type);
                s.writeInt(idsLen);
                for (long id : ids) {
                    s.writeLong(id);
                }
            }

            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isEmpty(@NonNull GosPackageState gosPackageState) {
        return gosPackageState.callLogScopes == null;
    }

    @NonNull
    public static CallLogScopesStorage deserialize(@NonNull GosPackageState gosPackageState) {
        byte[] ser = gosPackageState.callLogScopes;
        if (ser == null) {
            return new CallLogScopesStorage();
        }

        var s = new DataInputStream(new ByteArrayInputStream(ser));

        try {
            final int version = s.readByte();
            if (version != VERSION) {
                Log.e(TAG, "unexpected version " + version);
                return new CallLogScopesStorage();
            }

            long[][] idsByType = new long[CallLogScope.TYPE_COUNT][0];
            int totalCount = 0;

            do {
                int type = s.readByte();
                int cnt = s.readInt();

                if (type < 0 || type >= CallLogScope.TYPE_COUNT || cnt < 0
                        || cnt > MAX_COUNT_PER_PACKAGE - totalCount) {
                    Log.e(TAG, "invalid entry: type " + type + ", count " + cnt);
                    return new CallLogScopesStorage();
                }
                totalCount += cnt;

                long[] ids = new long[cnt];
                for (int i = 0; i < cnt; ++i) {
                    ids[i] = s.readLong();
                }

                idsByType[type] = ids;
            } while (s.available() != 0);

            return new CallLogScopesStorage(idsByType);
        } catch (IOException e) {
            Log.e(TAG, "", e);
            return new CallLogScopesStorage();
        }
    }
}
