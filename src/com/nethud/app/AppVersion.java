package com.nethud.app;

import android.content.Context;
import android.content.pm.PackageManager;

/** The installed APK metadata is the only version source used by the UI. */
final class AppVersion {
    private AppVersion() {}

    static String label(Context context) {
        return context.getString(R.string.footer_version, number(context));
    }

    static String number(Context context) {
        String version = "?";
        try {
            String installed = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            if (installed != null && !installed.isEmpty()) {
                version = installed;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // Do not invent a version if installed metadata is unavailable.
        }
        return version;
    }
}
