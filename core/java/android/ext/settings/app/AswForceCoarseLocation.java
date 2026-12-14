package android.ext.settings.app;

import android.annotation.Hide;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.ext.settings.ExtSettings;

/**
 * When on, the app gets only approximate (coarse) location, even if it was granted the precise
 * location permission.
 */
@Hide
public class AswForceCoarseLocation extends AppSwitch {
    public static final AswForceCoarseLocation I = new AswForceCoarseLocation();

    private AswForceCoarseLocation() {
        gosPsFlag = GosPackageStateFlag.FORCE_COARSE_LOCATION;
        gosPsFlagNonDefault = GosPackageStateFlag.FORCE_COARSE_LOCATION_NON_DEFAULT;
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
        return ExtSettings.FORCE_COARSE_LOCATION_BY_DEFAULT.get(ctx);
    }
}
