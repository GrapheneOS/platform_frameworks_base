package android.app.automation;

import android.annotation.Hide;
import android.os.Parcel;
import android.os.Parcelable;

/**

 * Describes one parameter of a trigger/condition/action so the UI can build a form.


 */
@Hide
public final class AutomationParamDescriptor implements Parcelable {
    public static final int KIND_BOOLEAN = 0;
    public static final int KIND_INT = 1;
    public static final int KIND_ENUM = 2;     // stored value = selected index
    public static final int KIND_STRING = 3;
    public static final int KIND_MINUTES = 4;  // entered as HH:MM, stored as minutes since midnight
    // Stored as a string; the UI offers a picker and a free text entry for it.
    public static final int KIND_CONTACT = 5;       // a contact's phone number, or any number typed
    public static final int KIND_BT_DEVICE = 6;     // a paired Bluetooth device (name or address)
    public static final int KIND_WIFI_NETWORK = 7;  // a saved Wi-Fi network name (SSID)

    public final String name;
    public final String label;
    public final int kind;
    public final String[] options;   // only for KIND_ENUM

    public AutomationParamDescriptor(String name, String label, int kind, String[] options) {
        this.name = name;
        this.label = label;
        this.kind = kind;
        this.options = options == null ? new String[0] : options;
    }

    private AutomationParamDescriptor(Parcel in) {
        name = in.readString();
        label = in.readString();
        kind = in.readInt();
        String[] o = in.createStringArray();
        options = o == null ? new String[0] : o;
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(name);
        dest.writeString(label);
        dest.writeInt(kind);
        dest.writeStringArray(options);
    }

    public static final Creator<AutomationParamDescriptor> CREATOR = new Creator<AutomationParamDescriptor>() {
        @Override public AutomationParamDescriptor createFromParcel(Parcel in) { return new AutomationParamDescriptor(in); }
        @Override public AutomationParamDescriptor[] newArray(int size) { return new AutomationParamDescriptor[size]; }
    };
}
