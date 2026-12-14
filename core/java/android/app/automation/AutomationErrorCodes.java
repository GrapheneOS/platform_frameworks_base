package android.app.automation;

import android.annotation.Hide;

/**

 * 


 */
@Hide
public final class AutomationErrorCodes {
    private AutomationErrorCodes() {}

    public static final int OK = 0;
    public static final int INVALID_RULE = 1;
    public static final int UNKNOWN_TYPE = 2;
    public static final int PERMISSION_DENIED = 3;
    public static final int TOO_COMPLEX = 4;
    public static final int NOT_FOUND = 5;
    public static final int LIMIT_REACHED = 6;
    public static final int INTERNAL = 7;
    public static final int TIMEOUT = 8;
    public static final int NOT_CURRENT_USER = 9;
}
