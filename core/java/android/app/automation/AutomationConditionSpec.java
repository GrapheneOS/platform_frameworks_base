package android.app.automation;

import android.annotation.Hide;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/**

 * Describes one leaf condition: a type string plus parameters.


 */
@Hide
public final class AutomationConditionSpec implements Parcelable {
    public String type;
    public Bundle params = new Bundle();

    public AutomationConditionSpec() {}

    public AutomationConditionSpec(String type, Bundle params) {
        this.type = type;
        this.params = params == null ? new Bundle() : params;
    }

    private AutomationConditionSpec(Parcel in) {
        type = in.readString();
        Bundle b = in.readBundle(AutomationConditionSpec.class.getClassLoader());
        params = b == null ? new Bundle() : b;
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(type);
        dest.writeBundle(params);
    }

    public static final Creator<AutomationConditionSpec> CREATOR = new Creator<AutomationConditionSpec>() {
        @Override public AutomationConditionSpec createFromParcel(Parcel in) { return new AutomationConditionSpec(in); }
        @Override public AutomationConditionSpec[] newArray(int size) { return new AutomationConditionSpec[size]; }
    };
}
