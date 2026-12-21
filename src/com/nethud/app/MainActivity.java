package com.nethud.app;

import android.app.Activity;
import android.widget.FrameLayout;
import android.app.AlertDialog;
import android.util.Log;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.Manifest;


public class MainActivity extends Activity implements
        Runnable,
        DashboardHost {

    private DashboardView dashboard;
    private Handler handler;
    private NetHudSettings settings;
    private UiConfig uiConfig;
    private Context uiContext;


    private NetMonitor netMonitor;
    private final Runnable monitoringChanged = this::syncDashboard;
    private long lastGraphUiUpdate;
    private long lastChartUpdate;
// #if DEVELOPMENT
    private int perfLogCounter;
// #endif

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        if (state != null) DashboardView.restoreScreen(state.getBoolean("settings_open"));
        handler = new Handler(Looper.getMainLooper());
        settings = new NetHudSettings(this);

        applyUiConfig(
                settings.getUiConfig());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (dashboard != null) {
            state.putBoolean("settings_open", dashboard.isSettingsOpen());
        }
    }

    public void setUiLanguage(
            String languageId) {

        if (settings == null) {
            return;
        }

        settings.setUiLanguageId(
                languageId);

        applyUiConfig(
                settings.getUiConfig());

        refreshOverlayUi();
    }

    public void setUiTheme(
            String themeId) {

        if (settings == null) {
            return;
        }

        settings.setUiThemeId(
                themeId);

        applyUiConfig(
                settings.getUiConfig());

        refreshOverlayUi();
    }

    private void applyUiConfig(
            UiConfig config) {

        if (uiConfig != null && config != null && uiConfig.themeId.equals(config.themeId)
                && uiConfig.languageId.equals(config.languageId)) return;
        uiConfig =
                config != null
                        ? config
                        : new UiConfig(
                                UiConfig.LANGUAGE_SYSTEM,
                                Themes.ID_DARK);

        uiContext =
                UiResources.context(
                        this,
                        uiConfig.languageId);

        FrameLayout root = new FrameLayout(this);
        DashboardView next =
                new DashboardView(
                        this,
                        uiConfig,
                        this,
                        root);

        root.addView(next);
        next.installPanels();
        if (dashboard != null) next.restoreFrom(dashboard);
        dashboard = next;
        setContentView(root);

        next.setMonitoringPaused(settings.isMonitoringPaused());
        next.refreshPermissionState();

        if (netMonitor != null) {
            next.updateGraphs(
                    netMonitor.getGraphHistory());

            next.updateCpuChart(netMonitor);
        }

        lastGraphUiUpdate = 0;
    }

    private void refreshOverlayUi() {

        if (settings == null || settings.isMonitoringPaused() ||
                (!settings.wantsForeground() &&
                 (!settings.isHudVisible() || !Settings.canDrawOverlays(this)))) {

            return;
        }

        Intent intent =
                new Intent(
                        this,
                        OverlayService.class);

        intent.setAction(
                OverlayService.ACTION_REFRESH_SETTINGS);

        try {
            startService(intent);

        } catch (Exception e) {
            Log.w(
                    "NetHUD",
                    "Не удалось обновить UI HUD",
                    e);
        }
    }

    @Override
    protected void onResume() {
        NetMonitor.endBackgroundLoadWindow();

        super.onResume();

        MonitoringControl.listen(monitoringChanged);
        syncDashboard();
        dashboard.onHostResume();
        UpdateBridge.startup(this);
        UpdateBridge.observe(dashboard::refreshUpdateBanner);
        dashboard.refreshUpdateBanner();
        startHudServiceIfAllowed();
        NotificationPermission.requestOnce(this);
    }

    private void syncDashboard() {
        handler.removeCallbacks(this);
        boolean paused = settings.isMonitoringPaused();
        dashboard.setMonitoringPaused(paused);
        if (paused) {
            dropMonitor();
            return;
        }
        if (netMonitor == null) {
            netMonitor = NetMonitor.acquire(this);
            NetMonitor.beginForegroundLoadWindow();
        }
        lastGraphUiUpdate = lastChartUpdate = 0;
        handler.post(this);
    }

    private void releaseDashboard() {
        MonitoringControl.unlisten(monitoringChanged);
        handler.removeCallbacks(this);
        dropMonitor();
    }

    private void dropMonitor() {
        if (netMonitor != null) {
            NetMonitor.endForegroundLoadWindow();
            netMonitor.release();
            netMonitor = null;
        }
    }

    @Override
    public void requestOverlayPermission() {

        Uri packageUri =
                Uri.parse(
                        "package:"
                        + getPackageName());

        Intent detailsIntent =
                new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        packageUri);

        try {
            startActivity(detailsIntent);
            return;

        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(
                    "NetHUD",
                    "Не удалось открыть настройки приложения",
                    e);
        }

        Intent overlayIntent =
                new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        packageUri);

        try {
            startActivity(overlayIntent);

        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(
                    "NetHUD",
                    "Не удалось открыть настройки overlay",
                    e);

            showOverlaySettingsFallbackDialog();
        }
    }

    @Override
    public void recreateUi() {
        /*
         * Пересборка на месте вместо Activity.recreate():
         * тяжёлый recreate() на ряде прошивок уводит
         * задачу в фон. applyUiConfig создаёт новый
         * DashboardView с актуальной локалью и темой,
         * а статичный settingsOpenSticky возвращает
         * пользователя прямо в настройки.
         */
        if (settings == null) {
            return;
        }

        applyUiConfig(settings.getUiConfig());

        refreshOverlayUi();
    }

    @Override
    public void openUiSettings() {

        if (uiConfig == null) {
            return;
        }

        CharSequence[] items = {
                uiText(R.string.ui_language)
                        + ": "
                        + languageName(
                                uiConfig.languageId),

                uiText(R.string.ui_theme)
                        + ": "
                        + themeName(
                                uiConfig.themeId)
        };

        new AlertDialog.Builder(this)
                .setTitle(
                        uiText(
                                R.string.ui_settings_title))
                .setItems(
                        items,
                        (dialog, which) -> {

                            if (which == 0) {
                                showLanguageDialog();

                            } else if (which == 1) {
                                showThemeDialog();
                            }
                        })
                .setNegativeButton(
                        uiText(R.string.close),
                        null)
                .show();
    }

    private void showLanguageDialog() {

        final String[] ids = {
                UiConfig.LANGUAGE_SYSTEM,
                UiConfig.LANGUAGE_RU,
                UiConfig.LANGUAGE_EN
        };

        CharSequence[] labels = {
                uiText(R.string.language_system),
                uiText(R.string.language_russian),
                uiText(R.string.language_english)
        };

        int selected =
                indexOf(
                        ids,
                        uiConfig != null
                                ? uiConfig.languageId
                                : UiConfig.LANGUAGE_SYSTEM);

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle(
                                uiText(
                                        R.string.ui_language))
                        .setSingleChoiceItems(
                                labels,
                                selected,
                                null)
                        .setNegativeButton(
                                uiText(R.string.close),
                                null)
                        .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getListView()
                    .setOnItemClickListener(
                            (parent,
                             view,
                             position,
                             id) -> {

                                dialog.dismiss();

                                setUiLanguage(
                                        ids[position]);
                            });
        });

        dialog.show();
    }

    private void showThemeDialog() {

        final String[] ids = {
                Themes.ID_DARK,
                Themes.ID_AMOLED,
                Themes.ID_LIGHT
        };

        CharSequence[] labels = {
                uiText(R.string.theme_dark),
                uiText(R.string.theme_amoled),
                uiText(R.string.theme_light)
        };

        int selected =
                indexOf(
                        ids,
                        uiConfig != null
                                ? uiConfig.themeId
                                : Themes.ID_DARK);

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle(
                                uiText(
                                        R.string.ui_theme))
                        .setSingleChoiceItems(
                                labels,
                                selected,
                                null)
                        .setNegativeButton(
                                uiText(R.string.close),
                                null)
                        .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getListView()
                    .setOnItemClickListener(
                            (parent,
                             view,
                             position,
                             id) -> {

                                dialog.dismiss();

                                setUiTheme(
                                        ids[position]);
                            });
        });

        dialog.show();
    }

    private String languageName(
            String languageId) {

        if (UiConfig.LANGUAGE_RU.equals(
                languageId)) {

            return uiText(
                    R.string.language_russian);
        }

        if (UiConfig.LANGUAGE_EN.equals(
                languageId)) {

            return uiText(
                    R.string.language_english);
        }

        return uiText(
                R.string.language_system);
    }

    private String themeName(
            String themeId) {

        if (Themes.ID_AMOLED.equals(themeId)) {
            return uiText(
                    R.string.theme_amoled);
        }

        if (Themes.ID_LIGHT.equals(themeId)) {
            return uiText(
                    R.string.theme_light);
        }

        return uiText(
                R.string.theme_dark);
    }

    private static int indexOf(
            String[] values,
            String target) {

        for (int i = 0;
             i < values.length;
             i++) {

            if (values[i].equals(target)) {
                return i;
            }
        }

        return 0;
    }

    private void showOverlaySettingsFallbackDialog() {

        new AlertDialog.Builder(this)
                .setTitle(
                        uiText(
                                R.string.overlay_settings_error_title))
                .setMessage(
                        uiText(
                                R.string.overlay_settings_error_message))
                .setPositiveButton(
                        uiText(
                                R.string.open_settings),
                        (dialog, which) -> {

                            try {
                                startActivity(
                                        new Intent(
                                                Settings.ACTION_SETTINGS));

                            } catch (ActivityNotFoundException |
                                     SecurityException e) {

                                Log.e(
                                        "NetHUD",
                                        "Не удалось открыть общие настройки Android",
                                        e);
                            }
                        })
                .setNegativeButton(
                        uiText(
                                R.string.close),
                        null)
                .show();
    }

    private void startHudServiceIfAllowed() {
        if (settings.isMonitoringPaused()) return;
        Intent serviceIntent =
                new Intent(
                        this,
                        OverlayService.class);

        boolean allowed =
                Settings.canDrawOverlays(this);

        boolean visible =
                settings != null &&
                settings.isHudVisible();

        if ((!allowed || !visible) && !settings.wantsForeground()) {
            stopService(serviceIntent);
            return;
        }

        try {
            startForegroundService(
                    serviceIntent.setAction(OverlayService.ACTION_REFRESH_SETTINGS));
        } catch (Exception e) {
            Log.e(
                    "NetHUD",
                    "Не удалось запустить OverlayService",
                    e);
        }
    }


    private String uiText(
            int resourceId) {

        Context context =
                uiContext != null
                        ? uiContext
                        : this;

        return context.getString(
                resourceId);
    }

    @Override
    public void run() {
        if (netMonitor == null) return;
        NetSnapshot net = netMonitor.getSnapshot();
        NetLoadSnapshot foregroundLoad = netMonitor.getForegroundLoadSnapshot();
        NetLoadSnapshot backgroundLoad = netMonitor.getBackgroundLoadSnapshot();

        long now =
                SystemClock.elapsedRealtime();

        /*
         * Тексты и графики обновляются раз в секунду:
         * модель живёт на такте 500 мс, но экранная
         * перерисовка вдвое реже режет цену интерфейса
         * без потери полевой читаемости.
         */
        if (dashboard != null &&
            (lastGraphUiUpdate == 0 ||
             now - lastGraphUiUpdate >= 1000)) {

            dashboard.updateDashboard(
                    net,
                    foregroundLoad,
                    backgroundLoad);

            /*
             * Графики — раз в две секунды: история
             * прирастает парой семплов за шаг, цена
             * перерисовки двух чартов делится надвое.
             * Тексты остаются на секундном такте.
             */
            if (lastChartUpdate == 0 ||
                now - lastChartUpdate >= 2000) {

                dashboard.updateGraphs(
                        netMonitor.getGraphHistory());

                dashboard.updateCpuChart(netMonitor);

                lastChartUpdate = now;
            }

            lastGraphUiUpdate = now;

// #if DEVELOPMENT
            /*
             * Замеры без ручных скринов: раз в ~10 с
             * строка в logcat с раскладкой CPU и
             * состоянием шторки. Файлов нет — только
             * системный буфер.
             * Снять: logcat -s NetHUD-PERF -v time
             */
            if (++perfLogCounter >= 10) {
                perfLogCounter = 0;

                Log.i(
                        "NetHUD-PERF",
                        String.format(
                                java.util.Locale.ROOT,
                                "sheet=%s win=%s cpu=%.0f%% "
                                + "ui=%.1f%% probes=%.1f%% "
                                + "other=%.1f%% soc=%.1f%% "
                                + "core=%d:%.0f%%",
                                dashboard.isDiagSheetOpen()
                                        ? "open"
                                        : "closed",
                                Format.duration(
                                        foregroundLoad
                                                .windowMs),
                                foregroundLoad
                                        .cpuMsPerMinute
                                        / 600.0,
                                foregroundLoad
                                        .mainMsPerMinute
                                        / 600.0,
                                foregroundLoad
                                        .probeMsPerMinute
                                        / 600.0,
                                foregroundLoad
                                        .otherMsPerMinute
                                        / 600.0,
                                foregroundLoad.socPercent,
                                foregroundLoad.topCore,
                                foregroundLoad
                                        .topCorePercent));
            }
// #endif
        }

        handler.postDelayed(
                this,
                PollingIntervals.DASHBOARD_MS);
    }

    @Override
    protected void onPause() {
        UpdateBridge.unobserve();
        if (dashboard != null) {
            dashboard.onHostPause();
        }

        releaseDashboard();
        super.onPause();
        if (!settings.isMonitoringPaused()) NetMonitor.beginBackgroundLoadWindow();
    }

    @Override
    protected void onDestroy() {
        releaseDashboard();
        super.onDestroy();
    }
}
