package com.android.internal.pm.parsing.pkg;

import android.annotation.Hide;
import android.ext.AppInfoExt;

@Hide
public interface PackageExtIface {
    AppInfoExt toAppInfoExt(PackageImpl pkg);
}
