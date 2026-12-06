package com.android.server.devicepolicy;

import static com.google.common.truth.Truth.assertThat;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.ext.AppInfoExt;
import android.ext.AppInfoExtFlag;
import android.ext.PackageId;
import android.util.Pair;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Run with: {@code atest FrameworksServicesTests:ManagedProfileGooglePlayTest}
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class ManagedProfileGooglePlayTest {
    private static final int PARENT = 0;
    private static final int PROFILE = 10;
    private static final String ADMIN = "com.example.dpc";

    private static final List<String> PLAY_IN_ORDER =
            List.of(PackageId.GMS_CORE_NAME, PackageId.PLAY_STORE_NAME);

    private static final class FakePackages implements ManagedProfileGooglePlay.Packages {
        final Map<Pair<String, Integer>, ApplicationInfo> installed = new HashMap<>();
        final List<String> installCalls = new ArrayList<>();
        final Map<String, Integer> installResults = new HashMap<>();

        void add(String pkg, int userId, int packageId, int extFlags) {
            ApplicationInfo ai = new ApplicationInfo();
            ai.packageName = pkg;
            ai.setExt(new AppInfoExt(packageId, extFlags, 0L));
            installed.put(Pair.create(pkg, userId), ai);
        }

        @Override
        public ApplicationInfo getApplicationInfo(String packageName, int userId) {
            return installed.get(Pair.create(packageName, userId));
        }

        @Override
        public int installExistingPackage(String packageName, int userId) {
            installCalls.add(packageName + "@" + userId);
            int res = installResults.getOrDefault(packageName,
                    PackageManager.INSTALL_SUCCEEDED);
            if (res == PackageManager.INSTALL_SUCCEEDED) {
                // Packages are shared between users, the profile gets the same APK
                installed.put(Pair.create(packageName, userId),
                        installed.get(Pair.create(packageName, PARENT)));
            }
            return res;
        }
    }

    private static FakePackages withGenuinePlayInParent(boolean adminDependsOnPlay) {
        var p = new FakePackages();
        p.add(ADMIN, PARENT, PackageId.UNKNOWN,
                adminDependsOnPlay ? 1 << AppInfoExtFlag.HAS_GMSCORE_CLIENT_LIBRARY : 0);
        p.add(PackageId.GMS_CORE_NAME, PARENT, PackageId.GMS_CORE, 0);
        p.add(PackageId.PLAY_STORE_NAME, PARENT, PackageId.PLAY_STORE, 0);
        return p;
    }

    private static boolean run(FakePackages p) {
        return ManagedProfileGooglePlay.maybeInstall(p, ADMIN, PARENT, PROFILE);
    }

    @Test
    public void adminDependsOnPlay_installsGmsCoreThenPlayStoreIntoProfile() {
        var p = withGenuinePlayInParent(true);

        assertThat(run(p)).isTrue();
        assertThat(p.installCalls).containsExactly(
                PackageId.GMS_CORE_NAME + "@" + PROFILE,
                PackageId.PLAY_STORE_NAME + "@" + PROFILE).inOrder();
    }

    @Test
    public void adminDoesNotDependOnPlay_installsNothing() {
        var p = withGenuinePlayInParent(false);

        assertThat(run(p)).isFalse();
        assertThat(p.installCalls).isEmpty();
    }

    @Test
    public void adminNotInstalledInParent_installsNothing() {
        var p = withGenuinePlayInParent(true);
        p.installed.remove(Pair.create(ADMIN, PARENT));

        assertThat(run(p)).isFalse();
        assertThat(p.installCalls).isEmpty();
    }

    @Test
    public void anyPlayPackageMissingInParent_installsNothing() {
        for (String missing : PLAY_IN_ORDER) {
            var p = withGenuinePlayInParent(true);
            p.installed.remove(Pair.create(missing, PARENT));

            assertThat(run(p)).isFalse();
            assertThat(p.installCalls).isEmpty();
        }
    }

    @Test
    public void anyPlayPackageNotGenuine_installsNothing() {
        // e.g. a package with the same name that isn't signed by Google
        for (String fake : PLAY_IN_ORDER) {
            var p = withGenuinePlayInParent(true);
            p.add(fake, PARENT, PackageId.UNKNOWN, 0);

            assertThat(run(p)).isFalse();
            assertThat(p.installCalls).isEmpty();
        }
    }

    @Test
    public void packageIdOfOtherPlayPackage_isNotAccepted() {
        // a genuine GmsCore APK can't stand in for Play Store
        var p = withGenuinePlayInParent(true);
        p.add(PackageId.PLAY_STORE_NAME, PARENT, PackageId.GMS_CORE, 0);

        assertThat(run(p)).isFalse();
        assertThat(p.installCalls).isEmpty();
    }

    @Test
    public void gmsCoreInstallFailure_stopsBeforePlayStore() {
        var p = withGenuinePlayInParent(true);
        p.installResults.put(PackageId.GMS_CORE_NAME, PackageManager.INSTALL_FAILED_INTERNAL_ERROR);

        assertThat(run(p)).isFalse();
        assertThat(p.installCalls).containsExactly(PackageId.GMS_CORE_NAME + "@" + PROFILE);
    }

    @Test
    public void playStoreInstallFailure_isNotTrusted() {
        var p = withGenuinePlayInParent(true);
        p.installResults.put(PackageId.PLAY_STORE_NAME,
                PackageManager.INSTALL_FAILED_INTERNAL_ERROR);

        assertThat(run(p)).isFalse();
    }

    @Test
    public void genuinePackageAlreadyInProfile_isNotReinstalled() {
        var p = withGenuinePlayInParent(true);
        p.add(PackageId.GMS_CORE_NAME, PROFILE, PackageId.GMS_CORE, 0);

        assertThat(run(p)).isTrue();
        assertThat(p.installCalls).containsExactly(PackageId.PLAY_STORE_NAME + "@" + PROFILE);
    }

    @Test
    public void nonGenuinePackageAlreadyInProfile_isNotTrusted() {
        var p = withGenuinePlayInParent(true);
        p.add(PackageId.PLAY_STORE_NAME, PROFILE, PackageId.UNKNOWN, 0);

        assertThat(run(p)).isFalse();
    }
}
