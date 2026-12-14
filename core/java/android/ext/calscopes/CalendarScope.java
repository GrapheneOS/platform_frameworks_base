package android.ext.calscopes;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * A single Calendar Scopes entry, as shown in the Calendar Scopes UI.
 */
@SystemApi
public final class CalendarScope implements Parcelable {
    /**
     * A whole calendar with all of its events, identified by its
     * {@link android.provider.CalendarContract.Calendars#_ID}.
     */
    public static final int TYPE_CALENDAR = 0;
    /** A single event, identified by its {@link android.provider.CalendarContract.Events#_ID}. */
    public static final int TYPE_EVENT = 1;
    public static final int TYPE_COUNT = 2;

    public final int type;
    public final long id;
    @Nullable
    public final String title;
    @Nullable
    public final String summary;

    public CalendarScope(int type, long id, @Nullable String title, @Nullable String summary) {
        this.type = type;
        this.id = id;
        this.title = title;
        this.summary = summary;
    }

    CalendarScope(Parcel in) {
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
    public static final Creator<CalendarScope> CREATOR = new Creator<>() {
        @Override
        public CalendarScope createFromParcel(Parcel in) {
            return new CalendarScope(in);
        }

        @Override
        public CalendarScope[] newArray(int size) {
            return new CalendarScope[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }
}
