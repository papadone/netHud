package com.nethud.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;

public final class Receivers {

    private Receivers() {
    }

    public static boolean isScreenInteractive(
            PowerManager powerManager) {

        return powerManager == null ||
                powerManager.isInteractive();
    }

    public static void registerScreen(
            Context context,
            BroadcastReceiver receiver) {

        IntentFilter filter =
                new IntentFilter();

        filter.addAction(
                Intent.ACTION_SCREEN_ON);

        filter.addAction(
                Intent.ACTION_SCREEN_OFF);

        if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.TIRAMISU) {

            context.registerReceiver(
                    receiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED);

        } else {
            context.registerReceiver(
                    receiver,
                    filter);
        }
    }
}
