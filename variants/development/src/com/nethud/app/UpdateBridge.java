package com.nethud.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

final class UpdateBridge {
    private static final DevUpdateModel model = new DevUpdateModel();
    private static final java.util.concurrent.CopyOnWriteArrayList<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static Runnable banner;
    static void startup(Activity activity) { }
    static void observe(Runnable callback) { banner = callback; }
    static void unobserve() { banner = null; }
    static String available(Activity activity) { return model.available(); }
    static String state() { return model.state(); }
    static int progress() { return model.progress(); }
    static void listen(Runnable callback) { listeners.addIfAbsent(callback); }
    static void unlisten(Runnable callback) { listeners.remove(callback); }
    static void check() { model.check(); changed(); }
    static void start() { model.start(); changed(); advance(); }
    static void cancel() { model.cancel(); changed(); }
    static void finish() { model.finish(); changed(); }
    static void open(Activity activity) { activity.startActivity(new Intent(activity, UpdateActivity.class)); }
    private static void changed() {
        if (banner != null) banner.run();
        for (Runnable listener : listeners) listener.run();
    }
    private static void advance() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!"downloading".equals(model.state())) return;
            model.step(); changed();
            if ("downloading".equals(model.state())) advance();
        }, 350);
    }
}
