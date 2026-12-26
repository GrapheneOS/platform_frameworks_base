package com.android.server.pm.ext;

import android.Manifest;
import android.app.compat.gms.GDialerPackageFlag;
import android.content.pm.GosPackageState;
import android.content.pm.PackageManagerInternal;
import android.ext.PackageId;

import com.android.server.LocalServices;

class GDialerHooks extends PackageHooks {

    @Override
    public int overridePermissionState(String permission, int userId) {
        int flag;
        Integer flag2 = null;

        switch (permission) {
            // Allows to record the other side of the call (AudioSource.VOICE_DOWNLINK). This is
            // enough for Hold for Me and Direct My Call, which only listen to the call.
            case Manifest.permission.CAPTURE_AUDIO_OUTPUT:
                flag = GDialerPackageFlag.GRANT_CAPTURE_AUDIO_OUTPUT_PERM;
                flag2 = GDialerPackageFlag.GRANT_PERMS_FOR_CALL_SCREEN;
                break;
            // Required by android.telecom.Call#enterBackgroundAudioProcessing(), in addition to
            // CAPTURE_AUDIO_OUTPUT
            case Manifest.permission.MODIFY_AUDIO_ROUTING:
            // Required for playing audio to the other side of the call
            // (AudioDeviceInfo.TYPE_TELEPHONY output)
            case Manifest.permission.MODIFY_PHONE_STATE:
                flag = GDialerPackageFlag.GRANT_PERMS_FOR_CALL_SCREEN;
                break;
            default:
                return NO_PERMISSION_OVERRIDE;
        }

        GosPackageState gosPs = LocalServices.getService(PackageManagerInternal.class)
                .getGosPackageState(PackageId.G_DIALER_NAME, userId);

        if (gosPs.hasPackageFlag(flag)) {
            return PERMISSION_OVERRIDE_GRANT;
        }
        if (flag2 != null && gosPs.hasPackageFlag(flag2.intValue())) {
            return PERMISSION_OVERRIDE_GRANT;
        }

        return PERMISSION_OVERRIDE_REVOKE;
    }
}
