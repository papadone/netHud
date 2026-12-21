package com.nethud.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public final class UpdateResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if ("com.nethud.app.UPDATE_LATER".equals(intent.getAction())) {
            ((android.app.NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(607);
            return;
        }
        if (!"com.nethud.app.UPDATE_RESULT".equals(intent.getAction())) return;
        int id=intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1);
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        Intent confirm=status==PackageInstaller.STATUS_PENDING_USER_ACTION
                ?intent.getParcelableExtra(Intent.EXTRA_INTENT):null;
        UpdateCore.result(context,id,status,confirm);
    }
}
