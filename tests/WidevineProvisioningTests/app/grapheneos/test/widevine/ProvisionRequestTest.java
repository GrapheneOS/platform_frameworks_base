package grapheneos.test.widevine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.media.MediaDrm;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.net.URI;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class ProvisionRequestTest {
    private static final UUID WIDEVINE = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed");

    @Test
    public void returnsSelectedServer() throws Exception {
        assumeTrue("Widevine DRM required", MediaDrm.isCryptoSchemeSupported(WIDEVINE));
        String expectedAuthority = InstrumentationRegistry.getArguments()
                .getString("expectedAuthority");
        try (MediaDrm drm = new MediaDrm(WIDEVINE)) {
            URI url = URI.create(drm.getProvisionRequest().getDefaultUrl());
            assertEquals("https", url.getScheme());
            assertEquals(expectedAuthority, url.getRawAuthority());
        }
    }
}
