package grapheneos.test.widevine;

import static org.junit.Assert.assertTrue;

import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class WidevineProvisioningHostTest extends BaseHostJUnit4Test {
    private static final String PROPERTY = "persist.sys.widevine_provisioning_server";
    private static final String PACKAGE = "grapheneos.test.widevine";

    @Test
    public void grapheneOsProxy() throws DeviceNotAvailableException {
        checkServer("0", "widevineprovisioning.grapheneos.org");
    }

    @Test
    public void standardServer() throws DeviceNotAvailableException {
        checkServer("1", "www.googleapis.com");
    }

    private void checkServer(String value, String authority) throws DeviceNotAvailableException {
        String original = getDevice().executeShellCommand("getprop " + PROPERTY).trim();
        try {
            assertTrue("set " + PROPERTY, getDevice().setProperty(PROPERTY, value));
            runDeviceTests(new DeviceTestRunOptions(PACKAGE)
                    .setTestClassName(PACKAGE + ".ProvisionRequestTest")
                    .addInstrumentationArg("expectedAuthority", authority));
        } finally {
            assertTrue("restore " + PROPERTY, getDevice().setProperty(PROPERTY, original));
        }
    }
}
