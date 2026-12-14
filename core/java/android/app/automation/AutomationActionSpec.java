package android.app.automation;

import android.annotation.Hide;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/**

 * Describes one action: type, parameters, and an optional delay before it runs.


 */
@Hide
public final class AutomationActionSpec implements Parcelable {
    public String type;
    public Bundle params = new Bundle();
    public long delayMillis;

    public AutomationActionSpec() {}

    public AutomationActionSpec(String type, Bundle params, long delayMillis) {
        this.type = type;
        this.params = params == null ? new Bundle() : params;
        this.delayMillis = delayMillis;
    }

    private AutomationActionSpec(Parcel in) {
        type = in.readString();
        Bundle b = in.readBundle(AutomationActionSpec.class.getClassLoader());
        params = b == null ? new Bundle() : b;
        delayMillis = in.readLong();
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(type);
        dest.writeBundle(params);
        dest.writeLong(delayMillis);
    }

    public static final Creator<AutomationActionSpec> CREATOR = new Creator<AutomationActionSpec>() {
        @Override public AutomationActionSpec createFromParcel(Parcel in) { return new AutomationActionSpec(in); }
        @Override public AutomationActionSpec[] newArray(int size) { return new AutomationActionSpec[size]; }
    };
}
