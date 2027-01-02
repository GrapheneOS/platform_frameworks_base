package com.android.server.pm.ext;

import com.android.internal.pm.pkg.component.ParsedProvider;
import com.android.internal.pm.pkg.parsing.PackageParsingHooks;

class PixelModemServiceParsingHooks extends PackageParsingHooks {

    @Override
    public boolean shouldSkipProvider(ParsedProvider p) {
        // Modem log DocumentsProvider which shows up as a "Pixel Logger" root in the Files app.
        // Pixel Logger isn't included and nothing else uses this provider.
        return "com.google.android.modem.pms.logging.documents".equals(p.getAuthority());
    }
}
