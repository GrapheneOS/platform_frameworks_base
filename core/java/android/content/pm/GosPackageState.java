package android.content.pm;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.annotation.UserIdInt;
import android.app.ActivityThread;
import android.app.PropertyInvalidatedCache;
import android.content.Context;
import android.ext.DerivedPackageFlag;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.RemoteException;
import android.os.UserHandle;
import android.permission.PermissionManager;
import android.util.Log;
import android.util.SparseArray;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Objects;

/**
 * GrapheneOS-specific persistent package state, stored in per-user PackageUserState.
 * <p>
 * GosPackageState has a special handling for sharedUid packages. All packages in a given sharedUid
 * share the same GosPackageState. This was done because in some cases (e.g. when an app accesses
 * MediaProvider via FUSE) there's no way to retrieve the package name, only UID is available.
 * Manually merging GosPackageStates of sharedUid members would be too complex.
 */
@SystemApi
public final class GosPackageState implements Parcelable {
    @Hide public final long flagStorage1;
    // flags that have package-specific meaning
    @Hide public final long packageFlagStorage;
    @Nullable
    public final byte[] storageScopes;
    @Nullable
    public final byte[] contactScopes;
    @Nullable
    public final byte[] callLogScopes;
    @Nullable
    public final byte[] calendarScopes;
    @Nullable
    public final byte[] locationScopes;
    @Nullable
    public final byte[] smsScopes;
    /**
     * These flags are lazily derived from persistent state. They are intentionally skipped from
     * equals() and hashCode(). derivedFlags are stored here for performance reasons, to avoid
     * performing separate IPC to fetch them.
     * <p>
     * Note that calculation of derived flags is skipped unless a GosPackageState flag is set that
     * depends on derived flags, @see {@link com.android.server.pm.GosPackageStatePmHooks#maybeDeriveFlags}
     * <p>
     * If package is part of sharedUid, then its derivedFlags are calculated across all
     * sharedUid member packages. See GosPackageState javadoc for reasoning.
     */
    @Hide @DerivedPackageFlag.Enum public int derivedFlags;

    @Hide public static final GosPackageState DEFAULT = createEmpty();

    /**
     * A sentinel value that is returned when the package is not installed (e.g. when it was racily
     * uninstalled) and when the caller doesn't have access to the actual GosPackageState.
     */
    @Hide public static final GosPackageState NONE = createEmpty();

    @Hide
    public GosPackageState(long flagStorage1, long packageFlagStorage,
                           @Nullable byte[] storageScopes, @Nullable byte[] contactScopes,
                           @Nullable byte[] callLogScopes, @Nullable byte[] calendarScopes,
                           @Nullable byte[] locationScopes, @Nullable byte[] smsScopes) {
        this.flagStorage1 = flagStorage1;
        this.packageFlagStorage = packageFlagStorage;
        this.storageScopes = storageScopes;
        this.contactScopes = contactScopes;
        this.callLogScopes = callLogScopes;
        this.calendarScopes = calendarScopes;
        this.locationScopes = locationScopes;
        this.smsScopes = smsScopes;
    }

    @Hide
    public GosPackageState(long flagStorage1, long packageFlagStorage,
                           @Nullable byte[] storageScopes, @Nullable byte[] contactScopes,
                           @Nullable byte[] callLogScopes, @Nullable byte[] calendarScopes,
                           @Nullable byte[] locationScopes) {
        this(flagStorage1, packageFlagStorage, storageScopes, contactScopes, callLogScopes,
                calendarScopes, locationScopes, null);
    }

    @Hide
    public GosPackageState(long flagStorage1, long packageFlagStorage,
                           @Nullable byte[] storageScopes, @Nullable byte[] contactScopes,
                           @Nullable byte[] callLogScopes, @Nullable byte[] calendarScopes) {
        this(flagStorage1, packageFlagStorage, storageScopes, contactScopes, callLogScopes,
                calendarScopes, null, null);
    }

    @Hide
    public GosPackageState(long flagStorage1, long packageFlagStorage,
                           @Nullable byte[] storageScopes, @Nullable byte[] contactScopes,
                           @Nullable byte[] callLogScopes) {
        this(flagStorage1, packageFlagStorage, storageScopes, contactScopes, callLogScopes, null,
                null, null);
    }

    @Hide
    public GosPackageState(long flagStorage1, long packageFlagStorage,
                           @Nullable byte[] storageScopes, @Nullable byte[] contactScopes) {
        this(flagStorage1, packageFlagStorage, storageScopes, contactScopes, null, null, null,
                null);
    }

    private static GosPackageState createEmpty() {
        return new GosPackageState(0L, 0L, null, null, null, null, null, null);
    }

    private static final int TYPE_NONE = 0;
    private static final int TYPE_DEFAULT = 1;
    private static final int TYPE_REGULAR = 2;

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        int type = TYPE_REGULAR;
        if (this == DEFAULT) {
            type = TYPE_DEFAULT;
        } else if (this == NONE) {
            type = TYPE_NONE;
        }
        dest.writeInt(type);
        if (type != TYPE_REGULAR) {
            return;
        }
        dest.writeLong(this.flagStorage1);
        dest.writeLong(this.packageFlagStorage);
        dest.writeByteArray(storageScopes);
        dest.writeByteArray(contactScopes);
        dest.writeByteArray(callLogScopes);
        dest.writeByteArray(calendarScopes);
        dest.writeByteArray(locationScopes);
        dest.writeByteArray(smsScopes);
        dest.writeInt(derivedFlags);
    }

    @NonNull
    public static final Creator<GosPackageState> CREATOR = new Creator<>() {
        @Override
        public GosPackageState createFromParcel(Parcel in) {
            switch (in.readInt()) {
                case TYPE_DEFAULT: return DEFAULT;
                case TYPE_NONE: return NONE;
            };
            var res = new GosPackageState(in.readLong(), in.readLong(),
                    in.createByteArray(), in.createByteArray(), in.createByteArray(),
                    in.createByteArray(), in.createByteArray(), in.createByteArray());
            res.derivedFlags = in.readInt();
            return res;
        }

        @Override
        public GosPackageState[] newArray(int size) {
            return new GosPackageState[size];
        }
    };

    @Override
    public int hashCode() {
        return Long.hashCode(flagStorage1) + Arrays.hashCode(storageScopes) + Arrays.hashCode(contactScopes) + Arrays.hashCode(callLogScopes) + Arrays.hashCode(calendarScopes) + Arrays.hashCode(locationScopes) + Arrays.hashCode(smsScopes) + Long.hashCode(packageFlagStorage);
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof GosPackageState o)) {
            return false;
        }
        if (this == o) {
            return true;
        }
        if (flagStorage1 != o.flagStorage1) {
            return false;
        }
        if (!Arrays.equals(storageScopes, o.storageScopes)) {
            return false;
        }
        if (!Arrays.equals(contactScopes, o.contactScopes)) {
            return false;
        }
        if (!Arrays.equals(callLogScopes, o.callLogScopes)) {
            return false;
        }
        if (!Arrays.equals(calendarScopes, o.calendarScopes)) {
            return false;
        }
        if (!Arrays.equals(locationScopes, o.locationScopes)) {
            return false;
        }
        if (!Arrays.equals(smsScopes, o.smsScopes)) {
            return false;
        }
        if (packageFlagStorage != o.packageFlagStorage) {
            return false;
        }
        return true;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public boolean hasFlag(@GosPackageStateFlag.Enum int flag) {
        return (this.flagStorage1 & (1L << flag)) != 0;
    }

    public boolean hasPackageFlag(int packageFlag) {
        return (this.packageFlagStorage & (1L << packageFlag)) != 0;
    }

    public boolean hasDerivedFlag(@DerivedPackageFlag.Enum int flag) {
        return (derivedFlags & flag) != 0;
    }

    public boolean hasDerivedFlags(@DerivedPackageFlag.Enum int flags) {
        return (derivedFlags & flags) == flags;
    }

    /** @see #NONE */
    public boolean isNone() {
        return this == NONE;
    }

    private static volatile SparseArray<String> flagNames;

    @Override
    public String toString() {
        if (this == DEFAULT) {
            return "GosPackageState.DEFAULT";
        }
        if (this == NONE) {
            return "GosPackageState.NONE";
        }
        var b = new StringBuilder("GosPackageState{");
        int origLength = b.length();
        if (flagStorage1 != 0) {
            SparseArray<String> flagNames = GosPackageState.flagNames;
            if (flagNames == null) {
                Field[] fields = GosPackageStateFlag.class.getDeclaredFields();
                int numFields = fields.length;
                flagNames = new SparseArray(numFields);
                for (int i = 0; i < numFields; ++i) {
                    Field f = fields[i];
                    int fieldValue;
                    try {
                        fieldValue = (int) f.get(null);
                    } catch (ReflectiveOperationException e) {
                        Log.e("GosPackageState", "", e);
                        continue;
                    }
                    flagNames.set(fieldValue, f.getName());
                }
                GosPackageState.flagNames = flagNames;
            }
            b.append("flags:");
            boolean first = true;
            for (int i = 0; i < Long.SIZE; ++i) {
                if (hasFlag(i)) {
                    String name = flagNames.get(i);
                    if (name == null) {
                        name = "UNKNOWN_FLAG_" + i;
                    }
                    b.append(first ? " " : " | ");
                    first = false;
                    b.append(name);
                }
            }
            b.append(", ");
        }
        if (packageFlagStorage != 0) {
            b.append("packageFlags: 0x");
            b.append(Long.toHexString(packageFlagStorage));
            b.append(", ");
        }
        if (storageScopes != null) {
            b.append("has storageScopes, ");
        }
        if (contactScopes != null) {
            b.append("has contactScopes, ");
        }
        if (callLogScopes != null) {
            b.append("has callLogScopes, ");
        }
        if (calendarScopes != null) {
            b.append("has calendarScopes, ");
        }
        if (locationScopes != null) {
            b.append("has locationScopes, ");
        }
        if (smsScopes != null) {
            b.append("has smsScopes, ");
        }
        if (b.length() != origLength) {
            // trim trailing comma + space
            b.setLength(b.length() - 2);
        }
        b.append('}');
        return b.toString();
    }

    @NonNull
    public static GosPackageState getForSelf(@NonNull Context context) {
        return get(context.getPackageName(), context.getUserId());
    }

    @NonNull
    @SuppressLint("UserHandleName")
    public static GosPackageState get(@NonNull String packageName, @NonNull UserHandle user) {
        return get(packageName, user.getIdentifier());
    }

    @NonNull
    public static GosPackageState get(@NonNull String packageName, @UserIdInt int userId) {
        return Objects.requireNonNull(sCache.query(new CacheQuery(packageName, userId)));
    }

    private record CacheQuery(String packageName, int userId) {}

    // invalidated by PackageManager#invalidatePackageInfoCache() (e.g. when
    // PackageManagerService#setGosPackageState succeeds)
    private static volatile PropertyInvalidatedCache<CacheQuery, GosPackageState> sCache =
            new PropertyInvalidatedCache<>(256, PermissionManager.CACHE_KEY_PACKAGE_INFO_CACHE,
                "getGosPackageState") {
        @Override
        public GosPackageState recompute(CacheQuery query) {
            try {
                return ActivityThread.getPackageManager().getGosPackageState(query.packageName, query.userId);
            } catch (RemoteException e) {
                throw e.rethrowFromSystemServer();
            }
        }
    };

    @NonNull
    @SuppressLint("UserHandleName")
    public Editor createEditor(@NonNull String packageName, @NonNull UserHandle user) {
        return createEditor(packageName, user.getIdentifier());
    }

    @NonNull
    public Editor createEditor(@NonNull String packageName, @UserIdInt int userId) {
        return new Editor(this, packageName, userId);
    }

    @NonNull
    @SuppressLint("UserHandleName")
    public static Editor edit(@NonNull String packageName, @NonNull UserHandle user) {
        return edit(packageName, user.getIdentifier());
    }

    @NonNull
    public static Editor edit(@NonNull String packageName, @UserIdInt int userId) {
        return GosPackageState.get(packageName, userId).createEditor(packageName, userId);
    }

    @Hide public static final int EDITOR_FLAG_KILL_UID_AFTER_APPLY = 1;
    @Hide public static final int EDITOR_FLAG_NOTIFY_UID_AFTER_APPLY = 1 << 1;

    public static class Editor {
        private final String packageName;
        private final int userId;
        private long flagStorage1;
        private long packageFlagStorage;
        private byte[] storageScopes;
        private byte[] contactScopes;
        private byte[] callLogScopes;
        private byte[] calendarScopes;
        private byte[] locationScopes;
        private byte[] smsScopes;
        private int editorFlags;

        @Hide
        public Editor(GosPackageState s, String packageName, int userId) {
            this.packageName = packageName;
            this.userId = userId;
            this.flagStorage1 = s.flagStorage1;
            this.packageFlagStorage = s.packageFlagStorage;
            this.storageScopes = s.storageScopes;
            this.contactScopes = s.contactScopes;
            this.callLogScopes = s.callLogScopes;
            this.calendarScopes = s.calendarScopes;
            this.locationScopes = s.locationScopes;
            this.smsScopes = s.smsScopes;
        }

        @NonNull
        public Editor setFlagState(@GosPackageStateFlag.Enum int flag, boolean state) {
            if (state) {
                addFlag(flag);
            } else {
                clearFlag(flag);
            }
            return this;
        }

        @NonNull
        public Editor addFlag(@GosPackageStateFlag.Enum int flag) {
            this.flagStorage1 |= (1L << flag);
            return this;
        }

        @NonNull
        public Editor clearFlag(@GosPackageStateFlag.Enum int flag) {
            this.flagStorage1 &= ~(1L << flag);
            return this;
        }

        @NonNull
        public Editor addPackageFlag(int flag) {
            this.packageFlagStorage |= (1L << flag);
            return this;
        }

        @NonNull
        public Editor clearPackageFlag(int flag) {
            this.packageFlagStorage &= ~(1L << flag);
            return this;
        }

        @NonNull
        public Editor setPackageFlagState(int flag, boolean state) {
            if (state) {
                addPackageFlag(flag);
            } else {
                clearPackageFlag(flag);
            }
            return this;
        }

        @NonNull
        public Editor setStorageScopes(@Nullable byte[] storageScopes) {
            this.storageScopes = storageScopes;
            return this;
        }

        @NonNull
        public Editor setContactScopes(@Nullable byte[] contactScopes) {
            this.contactScopes = contactScopes;
            return this;
        }

        @NonNull
        public Editor setCallLogScopes(@Nullable byte[] callLogScopes) {
            this.callLogScopes = callLogScopes;
            return this;
        }

        @NonNull
        public Editor setCalendarScopes(@Nullable byte[] calendarScopes) {
            this.calendarScopes = calendarScopes;
            return this;
        }

        @NonNull
        public Editor setLocationScopes(@Nullable byte[] locationScopes) {
            this.locationScopes = locationScopes;
            return this;
        }

        @NonNull
        public Editor setSmsScopes(@Nullable byte[] smsScopes) {
            this.smsScopes = smsScopes;
            return this;
        }

        @NonNull
        public Editor killUidAfterApply() {
            return setKillUidAfterApply(true);
        }

        @NonNull
        public Editor setKillUidAfterApply(boolean v) {
            if (v) {
                this.editorFlags |= EDITOR_FLAG_KILL_UID_AFTER_APPLY;
            } else {
                this.editorFlags &= ~EDITOR_FLAG_KILL_UID_AFTER_APPLY;
            }
            return this;
        }

        @NonNull
        public Editor setNotifyUidAfterApply(boolean v) {
            if (v) {
                this.editorFlags |= EDITOR_FLAG_NOTIFY_UID_AFTER_APPLY;
            } else {
                this.editorFlags &= ~EDITOR_FLAG_NOTIFY_UID_AFTER_APPLY;
            }
            return this;
        }

        // Returns true if the update was successfully applied and is scheduled to be written back
        // to storage. Actual writeback is performed asynchronously.
        public boolean apply() {
            try {
                return ActivityThread.getPackageManager().setGosPackageState(packageName, userId,
                        new GosPackageState(flagStorage1, packageFlagStorage, storageScopes, contactScopes, callLogScopes, calendarScopes, locationScopes, smsScopes),
                        editorFlags);
            } catch (RemoteException e) {
                throw e.rethrowFromSystemServer();
            }
        }
    }
}
