package com.android.server.devicepolicy;

import static com.google.common.truth.Truth.assertThat;

import android.util.ArrayMap;
import android.util.Xml;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.modules.utils.TypedXmlPullParser;
import com.android.modules.utils.TypedXmlSerializer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Run with: {@code atest FrameworksServicesTests:ActiveAdminTrustedInstallersTest}
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class ActiveAdminTrustedInstallersTest {

    private static final String STORE = "com.android.vending";
    private static final String STORE_CERT =
            "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83";

    @Test
    public void trustedInstallers_surviveXmlRoundTrip() throws Exception {
        ActiveAdmin admin = new ActiveAdmin(/* info= */ null, /* isParent= */ false);
        admin.trustedInstallers = new ArrayMap<>();
        admin.trustedInstallers.put(STORE, STORE_CERT);

        assertThat(roundTrip(admin).trustedInstallers).containsExactly(STORE, STORE_CERT);
    }

    @Test
    public void trustedInstallers_staysUnsetWhenNotSet() throws Exception {
        ActiveAdmin admin = new ActiveAdmin(/* info= */ null, /* isParent= */ false);

        assertThat(roundTrip(admin).trustedInstallers).isNull();
    }

    @Test
    public void trustedInstallers_invalidEntriesAreDropped() throws Exception {
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        TypedXmlSerializer out = startAdmin(outStream);
        out.startTag(null, "trusted-installers");
        writeEntry(out, STORE, STORE_CERT);
        writeEntry(out, "com.example.uppercase", STORE_CERT.toUpperCase(Locale.ROOT));
        writeEntry(out, "com.example.short", STORE_CERT.substring(2));
        writeEntry(out, "com.example.missing", null);
        out.endTag(null, "trusted-installers");
        endAdmin(out);

        assertThat(parse(outStream).trustedInstallers).containsExactly(STORE, STORE_CERT);
    }

    private static void writeEntry(TypedXmlSerializer out, String packageName,
            String certificateSha256) throws Exception {
        out.startTag(null, "trusted-installer");
        out.attribute(null, "package-name", packageName);
        if (certificateSha256 != null) {
            out.attribute(null, "certificate-sha256", certificateSha256);
        }
        out.endTag(null, "trusted-installer");
    }

    private static ActiveAdmin roundTrip(ActiveAdmin admin) throws Exception {
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        TypedXmlSerializer out = startAdmin(outStream);
        admin.writeToXml(out);
        endAdmin(out);
        return parse(outStream);
    }

    private static TypedXmlSerializer startAdmin(ByteArrayOutputStream outStream)
            throws Exception {
        TypedXmlSerializer out = Xml.newFastSerializer();
        out.setOutput(outStream, StandardCharsets.UTF_8.name());
        out.startDocument(null, true);
        out.startTag(null, "admin");
        return out;
    }

    private static void endAdmin(TypedXmlSerializer out) throws Exception {
        out.endTag(null, "admin");
        out.endDocument();
        out.flush();
    }

    private static ActiveAdmin parse(ByteArrayOutputStream outStream) throws Exception {
        TypedXmlPullParser parser = Xml.newFastPullParser();
        parser.setInput(new ByteArrayInputStream(outStream.toByteArray()),
                StandardCharsets.UTF_8.name());
        assertThat(parser.next()).isEqualTo(XmlPullParser.START_TAG);
        ActiveAdmin restored = new ActiveAdmin(/* info= */ null, /* isParent= */ false);
        restored.readFromXml(parser, /* shouldOverridePolicies= */ false);
        return restored;
    }
}
