package android.app.automation;

import android.annotation.Hide;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/**

 * Describes one trigger of a rule: a type string plus parameters.


 */
@Hide
public final class AutomationTriggerSpec implements Parcelable {
    public String type;
    public Bundle params = new Bundle();

    public AutomationTriggerSpec() {}

    public AutomationTriggerSpec(String type, Bundle params) {
        this.type = type;
        this.params = params == null ? new Bundle() : params;
    }

    private AutomationTriggerSpec(Parcel in) {
        type = in.readString();
        Bundle b = in.readBundle(AutomationTriggerSpec.class.getClassLoader());
        params = b == null ? new Bundle() : b;
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(type);
        dest.writeBundle(params);
    }

    public static final Creator<AutomationTriggerSpec> CREATOR = new Creator<AutomationTriggerSpec>() {
        @Override public AutomationTriggerSpec createFromParcel(Parcel in) { return new AutomationTriggerSpec(in); }
        @Override public AutomationTriggerSpec[] newArray(int size) { return new AutomationTriggerSpec[size]; }
    };
}
