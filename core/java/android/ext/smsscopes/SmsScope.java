package android.ext.smsscopes;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * A single SMS Scopes entry, as shown in the SMS Scopes UI.
 */
@SystemApi
public final class SmsScope implements Parcelable {
    /**
     * A whole conversation (SMS and MMS), identified by its
     * {@link android.provider.Telephony.Threads#_ID}.
     */
    public static final int TYPE_THREAD = 0;
    /**
     * Messages that the app wrote to the message store itself, i.e. messages whose
     * {@link android.provider.Telephony.TextBasedSmsColumns#CREATOR} is the app. {@link #id} is
     * unused.
     */
    public static final int TYPE_OWN_MESSAGES = 1;
    public static final int TYPE_COUNT = 2;

    public final int type;
    public final long id;
    @Nullable
    public final String title;
    @Nullable
    public final String summary;

    public SmsScope(int type, long id, @Nullable String title, @Nullable String summary) {
        this.type = type;
        this.id = id;
        this.title = title;
        this.summary = summary;
    }

    SmsScope(Parcel in) {
        type = in.readInt();
        id = in.readLong();
        title = in.readString();
        summary = in.readString();
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeInt(type);
        dest.writeLong(id);
        dest.writeString(title);
        dest.writeString(summary);
    }

    @NonNull
    public static final Creator<SmsScope> CREATOR = new Creator<>() {
        @Override
        public SmsScope createFromParcel(Parcel in) {
            return new SmsScope(in);
        }

        @Override
        public SmsScope[] newArray(int size) {
            return new SmsScope[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }
}
