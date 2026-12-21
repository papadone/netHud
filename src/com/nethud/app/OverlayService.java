package com.nethud.app;

import android.app.Notification;
import android.util.Log;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.SystemClock;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;


public class OverlayService extends Service implements
        Runnable,
        ScreenStateListener {

    private static final String CHANNEL_ID = "nethud_hud";
    private static final int NOTIFICATION_ID = 1;

    public static final String ACTION_REFRESH_SETTINGS =
            "REFRESH_SETTINGS";

    public static final String ACTION_SET_POSITION =
            "com.nethud.app.action.SET_HUD_POSITION";

    public static final String EXTRA_POSITION_X =
            "com.nethud.app.extra.HUD_X";

    public static final String EXTRA_POSITION_Y =
            "com.nethud.app.extra.HUD_Y";

    private WindowManager windowManager;
    private TextView hudView;
    /*
     * HUD обновляется раз в секунду: два кадра оверлея
     * в секунду стоили ~4% ядра при включённом экране.
     * Исключение — смена состояния «инета нет»:
     * полевой сигнал обрыва применяется мгновенно.
     */
    private long lastHudApplyAt;
    private boolean lastInternetOff;

    private String lastHudText;

    private final StringBuilder hudTextBuilder =
            new StringBuilder(32);

    private WindowManager.LayoutParams hudParams;
    private boolean hudAttached = false;
    private Handler handler;
    private NetHudSettings settings;
    private HudConfig config;

    private UiConfig uiConfig;
    private Context uiContext;

    private NetMonitor netMonitor;
    private boolean foreground;
    private boolean retired;
    private boolean overlayAllowed;

    private boolean showHud() {
        return config != null && config.hudVisible && overlayAllowed;
    }

    private boolean screenInteractive = true;
    private ScreenStateReceiver screenReceiver;
    private boolean screenReceiverRegistered;

    @Override
    public void onCreate() {
        super.onCreate();

        settings = new NetHudSettings(this);
        createNotificationChannel();
    }

    // Only initialize after the current start request has been validated and promoted.
    private void initialize() {
        handler =
                new Handler(
                        Looper.getMainLooper());

        PowerManager powerManager =
                (PowerManager)
                        getSystemService(
                                POWER_SERVICE);

        screenInteractive =
                Receivers.isScreenInteractive(
                        powerManager);

        registerScreenReceiver();

        windowManager =
                (WindowManager)
                        getSystemService(
                                WINDOW_SERVICE);

        hudView = new TextView(this);
        hudView.setTypeface(Typeface.MONOSPACE);

        lastHudText = "↓0B ↑0B | --";
        hudView.setText(lastHudText);

        hudView.setPadding(12, 6, 12, 6);

        hudParams =
                new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT);

        hudParams.gravity =
                Gravity.TOP |
                Gravity.CENTER_HORIZONTAL;

        hudParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
    }

    @Override
    public void run() {
        if (!foreground || !screenInteractive || netMonitor == null) return;
        if (!showHud()) {
            applySettingsToHud();
            return;
        }

        NetSnapshot net =
                netMonitor.getSnapshot();

        double rxRate =
                net.physicalRxRate;

        double txRate =
                net.physicalTxRate;

        /*
         * HUD показывает типичное TTFB окна,
         * а не последнюю отдельную WEB-пробу.
         */
        long latency =
                net.responseP50;

        boolean internetOff =
                net.internetOff;

        if (!hudAttached) {
            applySettingsToHud();
        }

        if (hudView != null &&
            hudAttached) {

            long uptime =
                    SystemClock.elapsedRealtime();

            boolean offChanged =
                    internetOff != lastInternetOff;

            if (!offChanged &&
                uptime - lastHudApplyAt < 950L) {

                if (handler != null &&
                    screenInteractive) {

                    handler.postDelayed(
                            this,
                            PollingIntervals.HUD_MS);
                }

                return;
            }

            lastHudApplyAt = uptime;
            lastInternetOff = internetOff;

            String nextHudText =
                    buildHudText(
                            rxRate,
                            txRate,
                            latency,
                            internetOff);

            if (!nextHudText.equals(
                    lastHudText)) {

                hudView.setText(
                        nextHudText);

                lastHudText =
                        nextHudText;
            }
        }

        if (handler != null &&
            screenInteractive) {

            handler.postDelayed(
                    this,
                    PollingIntervals.HUD_MS);
        }
    }

    private void appendFixedField(
            String value, int width) {

        for (int i = value.length();
             i < width;
             i++) {

            hudTextBuilder.append('\u00A0');
        }

        hudTextBuilder.append(value);
    }

    private String buildHudText(
            double rxRate,
            double txRate,
            long latency,
            boolean internetOff) {

        hudTextBuilder.setLength(0);

        if (config.rxEnabled) {
            appendFixedField(
                    Format.hudRate(rxRate, config.largeRateBits), 7);

            hudTextBuilder.append("↓");
        }

        if (config.txEnabled) {
            if (hudTextBuilder.length() > 0) {
                hudTextBuilder.append(" ");
            }

            appendFixedField(
                    Format.hudRate(txRate, config.largeRateBits), 7);

            hudTextBuilder.append("↑");
        }

        if (config.latencyEnabled) {
            if (hudTextBuilder.length() > 0) {
                hudTextBuilder.append(" | ");
            }

            if (internetOff) {
                hudTextBuilder.append(
                        uiContext.getString(
                                R.string.hud_inet_off));
            } else {
                appendFixedField(
                        Format.latency(
                                latency,
                                true), 6);
            }
        }

        return hudTextBuilder.toString();
    }

    private void applySettingsToHud() {
        if (config == null ||
            hudView == null ||
            windowManager == null ||
            hudParams == null) {

            return;
        }

        boolean landscape =
                getResources()
                        .getConfiguration()
                        .orientation
                == Configuration.ORIENTATION_LANDSCAPE;

        hudView.setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_PX,
                config.fontSize);

        hudView.setTextColor(config.textColor);

        hudParams.x = config.x(landscape);
        hudParams.y = config.y(landscape);

        boolean visible =
                foreground && screenInteractive && showHud();

        if (visible && !hudAttached) {
            try {
                windowManager.addView(
                        hudView,
                        hudParams);

                hudAttached = true;
            } catch (Exception e) {
                Log.e(
                        "NetHUD",
                        "Ошибка добавления HUD overlay",
                        e);
            }

        } else if (visible) {
            try {
                windowManager.updateViewLayout(
                        hudView,
                        hudParams);
            } catch (Exception e) {
                Log.e(
                        "NetHUD",
                        "Ошибка обновления HUD overlay",
                        e);
            }

        } else if (hudAttached) {
            try {
                windowManager.removeView(hudView);
            } catch (IllegalArgumentException ignored) {
            }

            hudAttached = false;
        }
    }

    private void applyHudPosition(
            int x,
            int y) {

        if (hudParams == null) {
            return;
        }

        hudParams.x = x;
        hudParams.y = y;

        if (!hudAttached ||
            hudView == null ||
            windowManager == null) {

            return;
        }

        try {
            windowManager.updateViewLayout(
                    hudView,
                    hudParams);
        } catch (Exception e) {
            Log.e(
                    "NetHUD",
                    "Ошибка перемещения HUD overlay",
                    e);
        }
    }

    private void applyUiConfig() {
        if (settings == null) {
            return;
        }

        uiConfig =
                settings.getUiConfig();

        uiContext =
                UiResources.context(
                        this,
                        uiConfig.languageId);
    }

    private Notification buildNotification() {

        Context textContext =
                uiContext != null
                        ? uiContext
                        : this;

        return new Notification.Builder(
                this,
                CHANNEL_ID)
                .setContentTitle(
                        textContext.getString(
                                R.string.notification_title))
                .setContentText(
                        textContext.getString(
                                showHud() ? R.string.notification_active : R.string.monitoring_active))
                .setSmallIcon(
                        notificationIconResId())
                .setOngoing(true)
                .build();
    }

    @Override
    public void onConfigurationChanged(
            Configuration newConfig) {

        super.onConfigurationChanged(newConfig);
        if (!foreground) return;

        applyUiConfig();
        applySettingsToHud();

        promote();
    }

    @Override
    public void onScreenStateChanged(
            boolean interactive) {

        if (!foreground) return;
        screenInteractive = interactive;
        if (interactive) overlayAllowed = Settings.canDrawOverlays(this);

        if (interactive) {
            startActiveWork();
        } else {
            stopActiveWork();
        }
    }

    private void registerScreenReceiver() {
        if (screenReceiverRegistered) {
            return;
        }

        screenReceiver =
                new ScreenStateReceiver(this);

        Receivers.registerScreen(
                this,
                screenReceiver);

        screenReceiverRegistered = true;
    }

    private void startActiveWork() {
        if (!foreground || !screenInteractive || config == null) {

            return;
        }

        if (netMonitor == null) {
            netMonitor =
                    NetMonitor.acquire(this);
        }

        applySettingsToHud();

        if (handler != null) {
            handler.removeCallbacks(this);
            if (showHud()) handler.post(this);
        }
    }

    private void stopActiveWork() {
        if (handler != null) {
            handler.removeCallbacks(this);
        }

        if (netMonitor != null) {
            netMonitor.release();
            netMonitor = null;
        }

        applySettingsToHud();
    }

    private int notificationIconResId() {

        int icon =
                getResources()
                        .getIdentifier(
                                "ic_stat_nethud",
                                "drawable",
                                getPackageName());

        if (icon != 0) {
            return icon;
        }

        Log.w(
                "NetHUD",
                "Собственная иконка уведомления не найдена");

        return android.R.drawable.ic_dialog_info;
    }

    private void createNotificationChannel() {
        NotificationManager manager =
                (NotificationManager)
                        getSystemService(
                                NOTIFICATION_SERVICE);

        if (manager == null) {
            Log.e(
                    "NetHUD",
                    "NotificationManager недоступен");
            return;
        }

        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        "NetHUD HUD",
                        NotificationManager.IMPORTANCE_LOW);

        manager.createNotificationChannel(channel);
    }

    private boolean promote() {
        try {
            startForeground(NOTIFICATION_ID, buildNotification());
            foreground = true;
            return true;
        } catch (RuntimeException denied) {
            Log.w("NetHUD", "Foreground promotion denied", denied);
            stopMonitoring();
            return false;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (retired) return START_NOT_STICKY;
        boolean manual = MonitoringControl.requested(intent);
        if (manual && !MonitoringControl.current(intent)) {
            // A stale request must never stop a newer successful session.
            if (!foreground) stopSelf(startId);
            return foreground ? START_STICKY : START_NOT_STICKY;
        }

        if (!manual && settings.isMonitoringPaused()) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        config = settings.getConfig();
        overlayAllowed = Settings.canDrawOverlays(this);
        if (!manual && !settings.wantsForeground() && !showHud()) {
            stopMonitoring();
            return START_NOT_STICKY;
        }

        applyUiConfig();
        boolean refresh = intent != null && ACTION_REFRESH_SETTINGS.equals(intent.getAction());
        if ((!foreground || refresh) && !promote()) {
            MonitoringControl.failed(intent);
            return START_NOT_STICKY;
        }
        if (handler == null) initialize();
        if (screenInteractive && (netMonitor == null || refresh)) startActiveWork();
        MonitoringControl.started(this, settings, manual);

        if (intent != null &&
            ACTION_SET_POSITION.equals(
                    intent.getAction())) {

            applyHudPosition(
                    intent.getIntExtra(
                            EXTRA_POSITION_X,
                            hudParams != null
                                    ? hudParams.x
                                    : 0),
                    intent.getIntExtra(
                            EXTRA_POSITION_Y,
                            hudParams != null
                                    ? hudParams.y
                                    : 0));

        } else if (refresh) {
            if (!screenInteractive) applySettingsToHud();
            if (hudAttached && netMonitor != null) {
                NetSnapshot latest = netMonitor.getSnapshot();
                lastHudText = buildHudText(latest.physicalRxRate, latest.physicalTxRate,
                        latest.responseP50, latest.internetOff);
                hudView.setText(lastHudText);
            }
        }

        return START_STICKY;
    }

    void stopMonitoring() {
        retired = true;
        MonitoringControl.detached(this);
        if (foreground) {
            foreground = false;
            stopActiveWork();
            stopForeground(STOP_FOREGROUND_REMOVE);
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        retired = true;
        foreground = false;
        MonitoringControl.detached(this);
        if (handler != null) {
            handler.removeCallbacks(this);
        }

        if (screenReceiverRegistered &&
            screenReceiver != null) {

            try {
                unregisterReceiver(
                        screenReceiver);
            } catch (IllegalArgumentException ignored) {
            }

            screenReceiverRegistered = false;
            screenReceiver = null;
        }

        if (netMonitor != null) {
            netMonitor.release();
            netMonitor = null;
        }

        if (windowManager != null &&
            hudView != null &&
            hudAttached) {

            try {
                windowManager.removeView(hudView);
            } catch (IllegalArgumentException ignored) {
            }
        }

        hudAttached = false;
        hudView = null;
        lastHudText = null;
        windowManager = null;

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
