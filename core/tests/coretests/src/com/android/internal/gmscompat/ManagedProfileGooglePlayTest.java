package com.android.internal.gmscompat;

import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.admin.DevicePolicyManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.ext.AppInfoExt;
import android.ext.AppInfoExtFlag;
import android.ext.PackageId;
import android.os.UserHandle;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;

import java.security.MessageDigest;
import java.util.List;

/**
 * Run with: {@code atest FrameworksCoreTests:ManagedProfileGooglePlayTest}
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class ManagedProfileGooglePlayTest {
    private static final String ADMIN = "com.test.dpc";
    private static final UserHandle PROFILE = UserHandle.of(10);
    private static final Signature PLAY_STORE_SIGNATURE = new Signature(new byte[] {1, 2, 3});

    private final PackageManager mPm = mock(PackageManager.class);
    private final IPackageManager mIpm = mock(IPackageManager.class);
    private final DevicePolicyManager mDpm = mock(DevicePolicyManager.class);

    @Before
    public void setUp() throws Exception {
        doThrow(new PackageManager.NameNotFoundException()).when(mPm)
                .getApplicationInfo(anyString(), anyInt());
        when(mIpm.installExistingPackageAsUser(anyString(), anyInt(), anyInt(), anyInt(), any()))
                .thenReturn(PackageManager.INSTALL_SUCCEEDED);

        doThrow(new PackageManager.NameNotFoundException()).when(mPm)
                .getPackageInfo(anyString(), anyInt());
    }

    @Test
    public void installsAndTrustsPlayStore() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.PLAY_STORE, 0);

        onManagedProfileCreated();

        InOrder order = inOrder(mIpm, mDpm);
        order.verify(mIpm).installExistingPackageAsUser(PackageId.GMS_CORE_NAME,
                PROFILE.getIdentifier(), 0, PackageManager.INSTALL_REASON_POLICY, null);
        order.verify(mIpm).installExistingPackageAsUser(PackageId.PLAY_STORE_NAME,
                PROFILE.getIdentifier(), 0, PackageManager.INSTALL_REASON_POLICY, null);
        byte[] expectedDigest = MessageDigest.getInstance("SHA-256")
                .digest(PLAY_STORE_SIGNATURE.toByteArray());
        order.verify(mDpm).addTrustedInstallerPackage(eq(PROFILE),
                eq(PackageId.PLAY_STORE_NAME), aryEq(expectedDigest));
    }

    @Test
    public void adminDoesNotDependOnPlay_doesNothing() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 0);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.PLAY_STORE, 0);

        onManagedProfileCreated();

        verifyNothingInstalledOrTrusted();
    }

    @Test
    public void playStoreNotGenuine_doesNothing() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.UNKNOWN, 0);

        onManagedProfileCreated();

        verifyNothingInstalledOrTrusted();
    }

    @Test
    public void playStoreCertificateLookupNotGenuine_doesNothing() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.UNKNOWN, 0);
        // Only the lookup that the certificate is taken from counts
        ApplicationInfo genuine = new ApplicationInfo();
        genuine.packageName = PackageId.PLAY_STORE_NAME;
        genuine.setExt(new AppInfoExt(PackageId.PLAY_STORE, 0, /* compatChanges= */ 0L));
        doReturn(genuine).when(mPm).getApplicationInfo(PackageId.PLAY_STORE_NAME, 0);

        onManagedProfileCreated();

        verifyNothingInstalledOrTrusted();
    }

    @Test
    public void gmsCoreNotInstalled_doesNothing() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.PLAY_STORE_NAME, PackageId.PLAY_STORE, 0);

        onManagedProfileCreated();

        verifyNothingInstalledOrTrusted();
    }

    @Test
    public void installFails_doesNotTrustPlayStore() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.PLAY_STORE, 0);
        when(mIpm.installExistingPackageAsUser(eq(PackageId.GMS_CORE_NAME), anyInt(), anyInt(),
                anyInt(), any())).thenReturn(PackageManager.INSTALL_FAILED_INTERNAL_ERROR);

        onManagedProfileCreated();

        verify(mIpm, never()).installExistingPackageAsUser(eq(PackageId.PLAY_STORE_NAME),
                anyInt(), anyInt(), anyInt(), any());
        verify(mDpm, never()).addTrustedInstallerPackage(any(), any(), any());
    }

    @Test
    public void callerCantInstall_doesNotThrow() throws Exception {
        installed(ADMIN, PackageId.UNKNOWN, 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY);
        installed(PackageId.GMS_CORE_NAME, PackageId.GMS_CORE, 0);
        installed(PackageId.PLAY_STORE_NAME, PackageId.PLAY_STORE, 0);
        when(mIpm.installExistingPackageAsUser(anyString(), anyInt(), anyInt(), anyInt(), any()))
                .thenThrow(new SecurityException());

        onManagedProfileCreated();

        verify(mDpm, never()).addTrustedInstallerPackage(any(), any(), any());
    }

    private void onManagedProfileCreated() {
        ManagedProfileGooglePlay.onManagedProfileCreated(mPm, mIpm, mDpm, ADMIN, PROFILE);
    }

    private void installed(String packageName, int packageId, int extFlags) throws Exception {
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = packageName;
        ai.setExt(new AppInfoExt(packageId, extFlags, /* compatChanges= */ 0L));
        doReturn(ai).when(mPm).getApplicationInfo(packageName, 0);

        PackageInfo pi = new PackageInfo();
        pi.packageName = packageName;
        pi.applicationInfo = ai;
        pi.signingInfo = new SigningInfo(SigningInfo.VERSION_SIGNING_BLOCK_V3,
                List.of(PLAY_STORE_SIGNATURE), /* publicKeys= */ null,
                /* signingCertificateHistory= */ null);
        doReturn(pi).when(mPm).getPackageInfo(packageName,
                PackageManager.GET_SIGNING_CERTIFICATES);
    }

    private void verifyNothingInstalledOrTrusted() throws Exception {
        verify(mIpm, never()).installExistingPackageAsUser(anyString(), anyInt(), anyInt(),
                anyInt(), any());
        verify(mDpm, never()).addTrustedInstallerPackage(any(), any(), any());
    }
}
