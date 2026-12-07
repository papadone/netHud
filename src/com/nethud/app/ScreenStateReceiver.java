package com.nethud.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class ScreenStateReceiver
        extends BroadcastReceiver {

    private final ScreenStateListener listener;

    public ScreenStateReceiver(
            ScreenStateListener listener) {

        this.listener = listener;
    }

    @Override
    public void onReceive(
            Context context,
            Intent intent) {

        if (intent == null) {
            return;
        }

        String action = intent.getAction();

        if (Intent.ACTION_SCREEN_OFF.equals(action)) {
            listener.onScreenStateChanged(false);

        } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
            listener.onScreenStateChanged(true);
        }
    }
}
