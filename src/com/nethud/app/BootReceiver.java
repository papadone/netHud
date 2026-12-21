package com.nethud.app;

import android.content.BroadcastReceiver;
import android.util.Log;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(
            Context context,
            Intent intent) {

        if (intent == null) {
            return;
        }

        String action = intent.getAction();

        if (!Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) &&
            !Intent.ACTION_BOOT_COMPLETED.equals(action)) {

            return;
        }

        NetHudSettings settings =
                new NetHudSettings(context);

        if (settings.isMonitoringPaused() || !settings.isAutostartEnabled() ||
                (!settings.wantsForeground() &&
                 (!settings.isHudVisible() || !Settings.canDrawOverlays(context)))) {

            return;
        }

        try {
            context.startForegroundService(
                    new Intent(
                            context,
                            OverlayService.class));
        } catch (Exception e) {
            Log.e(
                    "NetHUD",
                    "Не удалось запустить OverlayService после загрузки",
                    e);
        }
    }
}
