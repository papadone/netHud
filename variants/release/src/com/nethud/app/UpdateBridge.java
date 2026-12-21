package com.nethud.app;

import android.app.Activity;
import android.content.Intent;

final class UpdateBridge {
    private static Runnable refresh;
    private static final UpdateCore.Listener listener = value -> { if (refresh != null) refresh.run(); };
    static void startup(Activity a) {
        UpdateCore.reconcile(a);
        UpdateCore.resumePermission(a);
        UpdateCore.startup(a);
    }
    static void observe(Runnable callback) { refresh = callback; UpdateCore.listen(listener); }
    static void unobserve() { refresh = null; UpdateCore.unlisten(listener); }
    static String available(Activity activity) { return UpdateCore.prefs(activity).getString("available", ""); }
    static void open(Activity activity) { activity.startActivity(new Intent(activity, UpdateActivity.class)); }
}
