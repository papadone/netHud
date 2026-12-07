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
    private AppTheme uiTheme;

    private NetMonitor netMonitor;

    private boolean screenInteractive = true;
    private ScreenStateReceiver screenReceiver;
    private boolean screenReceiverRegistered;

    @Override
    public void onCreate() {
        super.onCreate();

        settings = new NetHudSettings(this);
        config = settings.getConfig();

        applyUiConfig();
        createNotificationChannel();

        startForeground(
                NOTIFICATION_ID,
                buildNotification());

        if (!Settings.canDrawOverlays(this) ||
            !config.hudVisible) {

            stopSelf();
            return;
        }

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

        applyThemeColor();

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

        applySettingsToHud();

        if (screenInteractive) {
            startActiveWork();
        }
    }

    @Override
    public void run() {
        if (!screenInteractive ||
            config == null) {

            return;
        }

        if (!config.hudVisible) {
            stopSelf();
            return;
        }

        if (netMonitor == null) {
            netMonitor =
                    NetMonitor.acquire(this);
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
            String value) {

        for (int i = value.length();
             i < 6;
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
                    Format.rate(
                            rxRate,
                            Format.STYLE_COMPACT));

            hudTextBuilder.append("↓");
        }

        if (config.txEnabled) {
            if (hudTextBuilder.length() > 0) {
                hudTextBuilder.append(" ");
            }

            appendFixedField(
                    Format.rate(
                            txRate,
                            Format.STYLE_COMPACT));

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
                                true));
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

        hudParams.x = config.x(landscape);
        hudParams.y = config.y(landscape);

        boolean visible =
                config.hudVisible
                && screenInteractive;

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

        uiTheme =
                Themes.resolve(
                        uiConfig.themeId);

        applyThemeColor();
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
                                R.string.notification_active))
                .setSmallIcon(
                        notificationIconResId())
                .setOngoing(true)
                .build();
    }

    private void applyThemeColor() {
        if (hudView == null) {
            return;
        }

        AppTheme palette =
                uiTheme != null
                        ? uiTheme
                        : Themes.defaultTheme();

        hudView.setTextColor(
                palette.textPrimary);
    }

    @Override
    public void onConfigurationChanged(
            Configuration newConfig) {

        super.onConfigurationChanged(newConfig);

        applyUiConfig();
        applySettingsToHud();

        startForeground(
                NOTIFICATION_ID,
                buildNotification());
    }

    @Override
    public void onScreenStateChanged(
            boolean interactive) {

        screenInteractive = interactive;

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
        if (!screenInteractive ||
            config == null ||
            !config.hudVisible ||
            !Settings.canDrawOverlays(this)) {

            return;
        }

        if (netMonitor == null) {
            netMonitor =
                    NetMonitor.acquire(this);
        }

        applySettingsToHud();

        if (handler != null) {
            handler.removeCallbacks(this);
            handler.post(this);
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

    @Override
    public int onStartCommand(
            Intent intent,
            int flags,
            int startId) {

        if (settings == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        config = settings.getConfig();
        applyUiConfig();

        if (!config.hudVisible ||
            !Settings.canDrawOverlays(this)) {

            stopSelf();
            return START_NOT_STICKY;
        }

        if (screenInteractive &&
            netMonitor == null) {

            startActiveWork();
        }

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

        } else if (intent != null &&
                   ACTION_REFRESH_SETTINGS.equals(
                           intent.getAction())) {

            applySettingsToHud();

            startForeground(
                    NOTIFICATION_ID,
                    buildNotification());
        }

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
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
