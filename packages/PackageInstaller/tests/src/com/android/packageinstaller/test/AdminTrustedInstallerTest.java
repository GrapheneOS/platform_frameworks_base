package com.android.packageinstaller.test;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;
import android.os.Process;

import com.android.packageinstaller.AdminTrustedInstaller;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class AdminTrustedInstallerTest {

    private static final int STORE_UID = 1010123;
    private static final String STORE_PACKAGE = "com.android.vending";
    private static final String OTHER_PACKAGE = "com.example.other";

    private DevicePolicyManager mDpm;

    @Before
    public void setUp() {
        mDpm = mock(DevicePolicyManager.class);
        when(mDpm.isTrustedInstallerPackage(STORE_PACKAGE)).thenReturn(true);
        when(mDpm.isTrustedInstallerPackage(OTHER_PACKAGE)).thenReturn(false);
    }

    private static ApplicationInfo appInfo(String packageName, int uid) {
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = packageName;
        ai.uid = uid;
        return ai;
    }

    @Test
    public void sessionInstallFromTrustedInstaller_isTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ false, appInfo(STORE_PACKAGE, STORE_UID), STORE_UID))
                .isTrue();
    }

    @Test
    public void sessionInstallFromOtherInstaller_isNotTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ false, appInfo(OTHER_PACKAGE, STORE_UID), STORE_UID))
                .isFalse();
    }

    @Test
    public void intentInstallFromTrustedInstaller_isNotTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ true, appInfo(STORE_PACKAGE, STORE_UID), STORE_UID))
                .isFalse();
        verify(mDpm, never()).isTrustedInstallerPackage(anyString());
    }

    @Test
    public void installProxiedForAnotherUid_isNotTrusted() {
        // e.g. the trusted installer launching an install on behalf of another app
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ false, appInfo(STORE_PACKAGE, STORE_UID), STORE_UID + 1))
                .isFalse();
        verify(mDpm, never()).isTrustedInstallerPackage(anyString());
    }

    @Test
    public void unknownSourceOrOrigin_isNotTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ false, /* sourceInfo= */ null, STORE_UID))
                .isFalse();
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* isIntentInstall= */ false, appInfo(STORE_PACKAGE, Process.INVALID_UID),
                Process.INVALID_UID))
                .isFalse();
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(/* dpm= */ null,
                /* isIntentInstall= */ false, appInfo(STORE_PACKAGE, STORE_UID), STORE_UID))
                .isFalse();
        verify(mDpm, never()).isTrustedInstallerPackage(anyString());
    }
}
