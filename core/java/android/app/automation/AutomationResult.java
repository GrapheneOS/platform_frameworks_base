package android.app.automation;

import android.annotation.Hide;
import android.os.Parcel;
import android.os.Parcelable;

/**

 * Outcome of a registration call or of a rule/action execution.


 */
@Hide
public final class AutomationResult implements Parcelable {
    public final boolean success;
    public final int errorCode;
    public final String message;
    public final int ruleId;

    public AutomationResult(boolean success, int errorCode, String message, int ruleId) {
        this.success = success;
        this.errorCode = errorCode;
        this.message = message;
        this.ruleId = ruleId;
    }

    public static AutomationResult success() {
        return new AutomationResult(true, AutomationErrorCodes.OK, "ok", 0);
    }

    public static AutomationResult success(String message) {
        return new AutomationResult(true, AutomationErrorCodes.OK, message, 0);
    }

    public static AutomationResult success(int ruleId) {
        return new AutomationResult(true, AutomationErrorCodes.OK, "ok", ruleId);
    }

    public static AutomationResult failure(int errorCode, String message) {
        return new AutomationResult(false, errorCode, message, 0);
    }

    private AutomationResult(Parcel in) {
        success = in.readInt() == 1;
        errorCode = in.readInt();
        message = in.readString();
        ruleId = in.readInt();
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(success ? 1 : 0);
        dest.writeInt(errorCode);
        dest.writeString(message);
        dest.writeInt(ruleId);
    }

    public static final Creator<AutomationResult> CREATOR = new Creator<AutomationResult>() {
        @Override public AutomationResult createFromParcel(Parcel in) { return new AutomationResult(in); }
        @Override public AutomationResult[] newArray(int size) { return new AutomationResult[size]; }
    };

    @Override public String toString() {
        return "AutomationResult{success=" + success + ", code=" + errorCode
                + ", msg=" + message + ", ruleId=" + ruleId + "}";
    }
}
