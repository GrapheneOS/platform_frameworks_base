package android.ext.settings.app;

import android.annotation.Hide;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.GosPackageState;
import android.content.pm.GosPackageStateFlag;
import android.ext.settings.ExtSettings;

@Hide
public class AswBlockPlayIntegrityApi extends AppSwitch {
    public static final AswBlockPlayIntegrityApi I = new AswBlockPlayIntegrityApi();

    private AswBlockPlayIntegrityApi() {
        gosPsFlag = GosPackageStateFlag.BLOCK_PLAY_INTEGRITY_API;
        gosPsFlagNonDefault = GosPackageStateFlag.BLOCK_PLAY_INTEGRITY_API_NON_DEFAULT;
        gosPsFlagSuppressNotif = GosPackageStateFlag.SUPPRESS_PLAY_INTEGRITY_API_NOTIF;
    }

    @Override
    protected boolean getDefaultValueInner(Context ctx, int userId, ApplicationInfo appInfo, GosPackageState ps, StateInfo si) {
        // Before BLOCK_PLAY_INTEGRITY_API_NON_DEFAULT was added, the block flag alone recorded a
        // per-app choice. Keep honoring it for apps that were blocked that way.
        if (ps.hasFlag(GosPackageStateFlag.BLOCK_PLAY_INTEGRITY_API)) {
            return true;
        }
        si.defaultValueReason = DVR_DEFAULT_SETTING;
        return ExtSettings.BLOCK_PLAY_INTEGRITY_API_BY_DEFAULT.get(ctx);
    }
}
