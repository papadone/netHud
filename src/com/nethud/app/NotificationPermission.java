package com.nethud.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

/** Optional notification visibility; never a prerequisite for HUD/monitor/boot. */
final class NotificationPermission {
    private static final String PREFS = "nethud_notification_permission";
    private static final String ATTEMPTED = "requested";
    private static final int REQUEST_CODE = 1401;

    private NotificationPermission() {}

    static void requestOnce(Activity activity) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (prefs.getBoolean(ATTEMPTED, false)) {
                return;
            }
            // Persist before the platform dialog: deny, dismiss, recreation,
            // process death and a failed request cannot produce a prompt loop.
            // Remember pre-grants too, so a later manual revoke is respected.
            if (!prefs.edit().putBoolean(ATTEMPTED, true).commit()) {
                return;
            }
            if (activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_CODE);
            }
        } catch (RuntimeException e) {
            Log.w("NetHUD", "Не удалось запросить разрешение уведомлений", e);
        }
    }
}
