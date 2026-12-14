package android.ext.callscopes;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.net.Uri;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * A single Call Log Scopes entry, as shown in the Call Log Scopes UI.
 */
@SystemApi
public final class CallLogScope implements Parcelable {
    /** A single call log entry, identified by its {@link android.provider.CallLog.Calls#_ID}. */
    public static final int TYPE_CALL = 0;
    /**
     * All calls with any phone number of a contact, identified by its
     * {@link android.provider.ContactsContract.Contacts#_ID}.
     */
    public static final int TYPE_CONTACT = 1;
    /**
     * All calls with a phone number, identified by the
     * {@link android.provider.ContactsContract.Data#_ID} of a phone number data row.
     */
    public static final int TYPE_NUMBER = 2;
    public static final int TYPE_COUNT = 3;

    public final int type;
    public final long id;

    @Nullable
    public final String title;
    @Nullable
    public final String summary;
    @Nullable
    public final Uri detailsUri;

    public CallLogScope(int type, long id, @Nullable String title, @Nullable String summary,
            @Nullable Uri detailsUri) {
        this.type = type;
        this.id = id;
        this.title = title;
        this.summary = summary;
        this.detailsUri = detailsUri;
    }

    CallLogScope(Parcel in) {
        type = in.readInt();
        id = in.readLong();
        title = in.readString();
        summary = in.readString();
        detailsUri = in.readParcelable(Uri.class.getClassLoader(), Uri.class);
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeInt(type);
        dest.writeLong(id);
        dest.writeString(title);
        dest.writeString(summary);
        dest.writeParcelable(detailsUri, 0);
    }

    @NonNull
    public static final Creator<CallLogScope> CREATOR = new Creator<>() {
        @Override
        public CallLogScope createFromParcel(Parcel in) {
            return new CallLogScope(in);
        }

        @Override
        public CallLogScope[] newArray(int size) {
            return new CallLogScope[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }
}
