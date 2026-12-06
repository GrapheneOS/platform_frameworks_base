package com.android.packageinstaller.test;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;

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

    private static ApplicationInfo appInfo(String packageName) {
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = packageName;
        ai.uid = STORE_UID;
        return ai;
    }

    @Test
    public void sessionInstallFromTrustedInstaller_isTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* hasSessionId= */ true, appInfo(STORE_PACKAGE)))
                .isTrue();
    }

    @Test
    public void sessionInstallFromOtherInstaller_isNotTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* hasSessionId= */ true, appInfo(OTHER_PACKAGE)))
                .isFalse();
    }

    @Test
    public void installWithoutSessionFromTrustedInstaller_isNotTrusted() {
        // ACTION_VIEW, ACTION_INSTALL_PACKAGE, or InstallStart launched explicitly with an APK URI
        // and any other action
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* hasSessionId= */ false, appInfo(STORE_PACKAGE)))
                .isFalse();
        verify(mDpm, never()).isTrustedInstallerPackage(anyString());
    }

    @Test
    public void unknownSourceOrNoDevicePolicyManager_isNotTrusted() {
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(mDpm,
                /* hasSessionId= */ true, /* sourceInfo= */ null))
                .isFalse();
        assertThat(AdminTrustedInstaller.isTrustedSessionInstaller(/* dpm= */ null,
                /* hasSessionId= */ true, appInfo(STORE_PACKAGE)))
                .isFalse();
        verify(mDpm, never()).isTrustedInstallerPackage(anyString());
    }
}
