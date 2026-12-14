package android.app.automation;

import android.annotation.Hide;
import android.os.Parcel;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.List;

/**

 * Describes a registered trigger/condition/action type for the UI.


 */
@Hide
public final class AutomationTypeDescriptor implements Parcelable {
    public static final int KIND_TRIGGER = 0;
    public static final int KIND_CONDITION = 1;
    public static final int KIND_ACTION = 2;

    public final String type;
    public final int kind;
    public final String label;
    public final String category;
    public final List<AutomationParamDescriptor> params;

    private AutomationTypeDescriptor(Builder b) {
        type = b.mType;
        kind = b.mKind;
        label = b.mLabel;
        category = b.mCategory;
        params = b.mParams;
    }

    private AutomationTypeDescriptor(Parcel in) {
        type = in.readString();
        kind = in.readInt();
        label = in.readString();
        category = in.readString();
        List<AutomationParamDescriptor> p = in.createTypedArrayList(AutomationParamDescriptor.CREATOR);
        params = p == null ? new ArrayList<>() : p;
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(type);
        dest.writeInt(kind);
        dest.writeString(label);
        dest.writeString(category);
        dest.writeTypedList(params);
    }

    public static final Creator<AutomationTypeDescriptor> CREATOR = new Creator<AutomationTypeDescriptor>() {
        @Override public AutomationTypeDescriptor createFromParcel(Parcel in) { return new AutomationTypeDescriptor(in); }
        @Override public AutomationTypeDescriptor[] newArray(int size) { return new AutomationTypeDescriptor[size]; }
    };

    /** Fluent builder used by every monitor / evaluator / executor. */
    public static final class Builder {
        private final String mType;
        private final int mKind;
        private String mLabel;
        private String mCategory = "General";
        private final List<AutomationParamDescriptor> mParams = new ArrayList<>();

        public Builder(String type, int kind) {
            mType = type;
            mKind = kind;
            mLabel = type;
        }

        public Builder setLabel(String label) { mLabel = label; return this; }
        public Builder setCategory(String category) { mCategory = category; return this; }

        public Builder addBoolean(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_BOOLEAN, null));
            return this;
        }
        public Builder addInt(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_INT, null));
            return this;
        }
        public Builder addEnum(String name, String label, String... options) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_ENUM, options));
            return this;
        }
        public Builder addString(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_STRING, null));
            return this;
        }
        /** A phone number: picked from the contacts, or typed. */
        public Builder addContact(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_CONTACT, null));
            return this;
        }

        /** A Bluetooth device: picked from the paired ones, or its name or address typed. */
        public Builder addBluetoothDevice(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_BT_DEVICE, null));
            return this;
        }

        /** A Wi-Fi network: picked from the saved ones, or its name typed. */
        public Builder addWifiNetwork(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_WIFI_NETWORK, null));
            return this;
        }

        public Builder addMinutes(String name, String label) {
            mParams.add(new AutomationParamDescriptor(name, label, AutomationParamDescriptor.KIND_MINUTES, null));
            return this;
        }

        public AutomationTypeDescriptor build() { return new AutomationTypeDescriptor(this); }
    }
}
