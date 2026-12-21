package com.nethud.app;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import java.lang.reflect.Field;

public final class QuickSettingsSuite {
    private static int checks;
    private static void check(String label, boolean ok) {
        if (!ok) throw new AssertionError(label);
        System.out.println("PASS " + label);
        checks++;
    }

    private static void checkTile(String label, MonitoringTile service, boolean active) {
        Tile tile = service.tile;
        check(label, tile.state == (active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE)
                && service.getString(R.string.app_name).equals(tile.label)
                && service.getString(active ? R.string.tile_on : R.string.tile_off).equals(tile.subtitle));
    }

    private static Object field(Object owner, String name) throws Exception {
        Class<?> type = owner instanceof Class ? (Class<?>)owner : owner.getClass();
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static Handler queue(Object owner) throws Exception {
        return (Handler)field(owner, "handler");
    }

    private static int leases() throws Exception {
        return (int)field(NetMonitor.class, "users");
    }

    private static Intent take() {
        Intent request = Context.request;
        Context.request = null;
        if (request == null || request.target != OverlayService.class) throw new AssertionError("start target");
        return request;
    }

    private static OverlayService deliver(Intent intent) {
        OverlayService service = new OverlayService();
        service.onCreate();
        service.onStartCommand(intent, 0, 1);
        return service;
    }

    private static void boot(Context context, String action) {
        new BootReceiver().onReceive(context, new Intent(context, BootReceiver.class).setAction(action));
    }

    public static void main(String[] args) throws Exception {
        MonitoringTile tile = new MonitoringTile();
        NetHudSettings prefs = new NetHudSettings(tile);
        tile.onStartListening();
        tile.onStartListening();
        check("shade reads state without work", tile.tile.state == Tile.STATE_INACTIVE &&
                Context.request == null && field(NetMonitor.class, "instance") == null);
        checkTile("inactive subtitle on first bind", tile, false);
        prefs.setHudVisible(false);
        Screen screen = new Screen();
        screen.onResume();
        int bannerBefore=screen.bannerRefresh;
        UpdateBridge.simulateResult();
        check("update result refreshes open dashboard",screen.bannerRefresh>bannerBefore);
        NetMonitor first = screen.netMonitor;
        screen.onPause();
        check("update listener removed on pause",UpdateBridge.listener==null);
        check("ordinary dashboard minimize retains 60 seconds", queue(first).queued.containsValue(60000L)
                && NetMonitor.isMeasuring() && Context.request == null);
        screen.onResume();
        check("normal reopen cancels retention", screen.netMonitor == first && leases() == 1
                && !queue(first).queued.containsValue(60000L));
        screen.onPause();
        prefs.setHudVisible(true);
        screen.onResume();
        OverlayService service = deliver(take());
        NetMonitor old = screen.netMonitor;
        check("HUD and dashboard share engine", leases() == 2 && service.wm.attached != null &&
                service.posted && tile.tile.state == Tile.STATE_ACTIVE && Context.cm.registrations == 2);
        checkTile("active subtitle after dashboard start", tile, true);
        WebProbeRunner web = (WebProbeRunner)field(old, "webProbeRunner");
        DnsProbeRunner dns = (DnsProbeRunner)field(old, "dnsProbeRunner");
        check("probes in flight", web.launch(1, 0) && dns.launch(1, 0) && HandlerThread.live == 2);
        tile.onClick();
        check("full stop removes timers, HUD and notification", !NetMonitor.isMeasuring() && leases() == 0 &&
                screen.paused && screen.handler.queued.isEmpty() && queue(service).queued.isEmpty() &&
                queue(old).queued.isEmpty() && service.wm.attached == null && !service.posted && service.stops == 1);
        check("stop cancels workers and callbacks", !web.isRunning() && !dns.isRunning() &&
                HandlerThread.live == 0 && Context.cm.unregistrations == 2 && tile.tile.state == Tile.STATE_INACTIVE);
        checkTile("inactive subtitle after stop", tile, false);
        int samples = android.os.Process.samples;
        web.updatePing(1, 0, 1, 1, true, "");
        dns.onDnsProbeResult(1, 0, 1, 1);
        service.onConfigurationChanged(service.getResources().config);
        old.markNetworkDirty();
        old.run();
        screen.run();
        service.run();
        service.onScreenStateChanged(true);
        service.onStartCommand(null, 0, 2);
        check("no sampling or requeue after late callbacks", android.os.Process.samples == samples &&
                queue(old).queued.isEmpty() && screen.handler.queued.isEmpty() && screen.renders == 0 &&
                !NetMonitor.isMeasuring() && service.wm.attached == null);
        screen.onPause();
        screen.onDestroy();
        service.onDestroy();
        tile.onStopListening();
        tile.onDestroy();
        tile = new MonitoringTile();
        tile.onStartListening();
        screen = new Screen();
        screen.onResume();
        boot(tile, Intent.ACTION_LOCKED_BOOT_COMPLETED);
        boot(tile, Intent.ACTION_BOOT_COMPLETED);
        check("recreated screen and both boot phases stay paused", new NetHudSettings(tile).isMonitoringPaused()
                && screen.paused && screen.netMonitor == null && Context.request == null &&
                prefs.isAutostartEnabled() && prefs.isHudVisible());
        check("sticky recreation while paused", !deliver(null).posted && leases() == 0);
        check("delayed refresh cannot restart", !deliver(new Intent(tile, OverlayService.class)
                .setAction(OverlayService.ACTION_REFRESH_SETTINGS)).posted && leases() == 0);
        Context.denied = true;
        tile.onClick();
        Context.denied = false;
        check("start denied", tile.tile.state == Tile.STATE_INACTIVE && prefs.isMonitoringPaused());
        tile.onClick();
        OverlayService denied = new OverlayService();
        denied.onCreate();
        denied.deny = true;
        denied.onStartCommand(take(), 0, 1);
        check("foreground promotion denied", !NetMonitor.isMeasuring() && prefs.isMonitoringPaused() &&
                tile.tile.state == Tile.STATE_INACTIVE && denied.stops == 1);
        tile.onClick();
        Intent late = take();
        Handler main = (Handler)field(MonitoringControl.class, "main");
        main.queued.keySet().iterator().next().run();
        check("timeout rejects delayed intent", !deliver(late).posted && main.queued.isEmpty());
        tile.onClick();
        Intent stale = take();
        checkTile("pending start keeps inactive subtitle", tile, false);
        check("pending start is inactive", !NetMonitor.isMeasuring() && tile.tile.state == Tile.STATE_INACTIVE);
        tile.onClick();
        tile.onClick();
        Intent fresh = take();
        service = deliver(stale);
        check("rapid on off on rejects stale start", !service.posted && leases() == 0);
        service.onStartCommand(fresh, 0, 2);
        service.onStartCommand(stale, 0, 3);
        service.onStartCommand(fresh, 0, 4);
        old.release();
        check("only latest start restores both consumers", leases() == 2 && !screen.paused &&
                screen.netMonitor != old && service.posted && tile.tile.state == Tile.STATE_ACTIVE &&
                screen.handler.queued.size() == 1 && queue(service).queued.size() == 1 && main.queued.isEmpty());
        screen.run();
        check("dashboard resumes rendering", screen.renders == 1);
        tile.onClick();
        screen.onPause();
        prefs.setHudVisible(false);
        prefs.setAutostartEnabled(false);
        tile.onTileRemoved();
        int updates = tile.tile.updates;
        screen.onResume();
        MonitoringControl.resume(screen);
        service = deliver(take());
        check("header resumes without tile, hidden HUD", !screen.paused && service.posted &&
                service.wm.attached == null && queue(service).queued.isEmpty() && leases() == 2 &&
                !prefs.isHudVisible() && !prefs.isAutostartEnabled() && tile.tile.updates == updates);
        boot(tile, Intent.ACTION_BOOT_COMPLETED);
        check("disabled autostart respected", Context.request == null);
        tile.onStartListening();
        checkTile("rebinding observes running session", tile, true);
        screen.onPause();
        NetMonitor engine = (NetMonitor)field(NetMonitor.class, "instance");
        service.onScreenStateChanged(false);
        engine.onScreenStateChanged(false);
        check("screen off dormant", !NetMonitor.isMeasuring() && queue(engine).queued.isEmpty() &&
                tile.tile.state == Tile.STATE_INACTIVE);
        checkTile("sleep refreshes subtitle", tile, false);
        service.onScreenStateChanged(true);
        checkTile("wake refreshes subtitle", tile, true);
        check("screen on resumes one session", leases() == 1 && tile.tile.state == Tile.STATE_ACTIVE);
        service.onDestroy();
        check("ordinary last release retains 60 seconds", queue(engine).queued.containsValue(60000L)
                && NetMonitor.isMeasuring());
        tile.onClick();
        check("stop in retention cancels immediately", queue(engine).queued.isEmpty() && !NetMonitor.isMeasuring());
        prefs.setHudVisible(true);
        Settings.allowed = false;
        tile.onClick();
        service = deliver(take());
        check("missing overlay permission preserves hidden foreground session", service.posted &&
                service.wm.attached == null && prefs.isHudVisible() && !prefs.isAutostartEnabled() && leases() == 1);
        service.onDestroy();
        engine = (NetMonitor)field(NetMonitor.class, "instance");
        ((Runnable)field(engine, "retentionTimeout")).run();
        check("normal retention expiry updates tile", !NetMonitor.isMeasuring() && tile.tile.state == Tile.STATE_INACTIVE);
        prefs.setAutostartEnabled(true);
        boot(tile, Intent.ACTION_BOOT_COMPLETED);
        service = deliver(take());
        check("autostart resumes only after manual resume", NetMonitor.isMeasuring() && service.posted);
        tile.onClick();
        check("final stop has no leases or workers", leases() == 0 && HandlerThread.live == 0);
        System.out.println(args[0] + " QS checks=" + checks + " failures=0");
    }
}
