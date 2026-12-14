package android.ext.settings.app;

import android.annotation.Hide;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.ext.settings.ExtSettings;

/**
 * Anti-fingerprinting per-app switch, applied in the app's own process by
 * {@link com.android.internal.app.AppFingerprintHooks}. Off by default, not available for system
 * apps.
 */
@Hide
public class AswSpoofBatteryState extends AppSwitch {
    public static final AswSpoofBatteryState I = new AswSpoofBatteryState();

    private AswSpoofBatteryState() {
        gosPsFlag = GosPackageStateFlag.SPOOF_BATTERY_STATE;
        gosPsFlagNonDefault = GosPackageStateFlag.SPOOF_BATTERY_STATE_NON_DEFAULT;
    }

    @Override
    public Boolean getImmutableValue(Context ctx, int userId, ApplicationInfo appInfo,
            GosPackageState ps, StateInfo si) {
        if (appInfo.isSystemApp()) {
            si.immutabilityReason = IR_IS_SYSTEM_APP;
            return false;
        }
        return null;
    }

    @Override
    protected boolean getDefaultValueInner(Context ctx, int userId, ApplicationInfo appInfo,
            GosPackageState ps, StateInfo si) {
        si.defaultValueReason = DVR_DEFAULT_SETTING;
        return ExtSettings.SPOOF_BATTERY_STATE_BY_DEFAULT.get(ctx);
    }
}
