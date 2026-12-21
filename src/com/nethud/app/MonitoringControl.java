package com.nethud.app;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.HashSet;
import java.util.UUID;

/** Process-local coordination. All lifecycle events and user commands run on main. */
final class MonitoringControl {
    // Bound a start that Android accepts but never delivers. No repeating timer.
    private static final long START_TIMEOUT_MS = 10_000L;
    private static final String REQUEST = "monitoring_request";
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final HashSet<Runnable> dashboards = new HashSet<>();
    private static final Runnable timeout = MonitoringControl::cancelRequest;
    private static String pending;
    private static OverlayService service;

    private MonitoringControl() {}

    static void listen(Runnable callback) { dashboards.add(callback); }
    static void unlisten(Runnable callback) { dashboards.remove(callback); }

    static void toggle(Context context) {
        if (NetMonitor.isMeasuring() || pending != null) {
            cancelRequest();
            new NetHudSettings(context).setMonitoringPaused(true);
            NetMonitor.stopNow();
            if (service != null) service.stopMonitoring();
            for (Runnable callback : dashboards) callback.run();
        } else {
            resume(context);
        }
    }

    static void resume(Context context) {
        if (pending != null) return;
        // A request alone is neither a running session nor permission to auto-start.
        pending = UUID.randomUUID().toString();
        Intent start = new Intent(context, OverlayService.class).putExtra(REQUEST, pending);
        main.postDelayed(timeout, START_TIMEOUT_MS);
        try {
            if (context.startForegroundService(start) == null) cancelRequest();
        } catch (RuntimeException denied) {
            cancelRequest();
            Log.w("NetHUD", "Monitoring start denied", denied);
        }
    }

    private static void cancelRequest() {
        main.removeCallbacks(timeout);
        pending = null;
    }

    static boolean requested(Intent intent) {
        return intent != null && intent.getStringExtra(REQUEST) != null;
    }

    static boolean current(Intent intent) {
        return pending != null && pending.equals(intent.getStringExtra(REQUEST));
    }

    static void failed(Intent intent) {
        if (requested(intent) && current(intent)) cancelRequest();
    }

    static void started(OverlayService owner, NetHudSettings settings, boolean manual) {
        service = owner;
        if (manual) {
            cancelRequest();
            settings.setMonitoringPaused(false);
            for (Runnable callback : dashboards) callback.run();
        }
    }

    static void detached(OverlayService owner) {
        if (service == owner) service = null;
    }
}
