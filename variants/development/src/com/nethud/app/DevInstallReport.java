package com.nethud.app;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

/** Read on demand off the UI thread. Never requests access to another package. */
final class DevInstallReport {
    private DevInstallReport() {}
    static String read(Context app, boolean ru) {
        try {
            String name = app.getPackageName();
            PackageInfo info = app.getPackageManager().getPackageInfo(name, 0);
            InstallTimeline timeline = new InstallTimeline(info.firstInstallTime, info.lastUpdateTime);
            long started = InstallTimeline.estimateStart(System.currentTimeMillis(),
                    SystemClock.elapsedRealtime(), Process.getStartElapsedRealtime());
            boolean readable = false;
            try {
                ActivityManager manager = app.getSystemService(ActivityManager.class);
                for (ApplicationExitInfo record : manager.getHistoricalProcessExitReasons(name, 0, 32)) {
                    if (name.equals(record.getProcessName())) {
                        timeline.consider(record.getTimestamp(), record.getReason());
                    }
                }
                readable = true;
            } catch (RuntimeException ignored) {
                // Installation and start times still come from independent APIs.
            }
            return timeline.describe(ru, Build.VERSION.SDK_INT,
                    info.versionName == null ? "?" : info.versionName, readable, started);
        } catch (Exception ignored) {
            return ru ? "Сведения об установке недоступны." : "Installation details unavailable.";
        }
    }
}
