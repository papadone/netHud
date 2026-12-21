package com.nethud.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;

public class NetHudSettings {

    private static final String PREFS = "nethud_settings";

    private static volatile boolean migrationChecked;

    private final SharedPreferences prefs;

    public NetHudSettings(Context context) {
        prefs = openPreferences(context);
    }

    public static SharedPreferences openPreferences(
            Context context) {

        Context app =
                context.getApplicationContext();

        Context device =
                app.createDeviceProtectedStorageContext();

        UserManager userManager =
                (UserManager) app.getSystemService(
                        Context.USER_SERVICE);

        /*
         * Проверка миграции нужна только один раз за жизнь процесса.
         *
         * До разблокировки флаг не выставляем:
         * credential-protected storage ещё недоступен,
         * поэтому перенос должен остаться возможным после unlock.
         */
        if (!migrationChecked &&
            !app.isDeviceProtectedStorage() &&
            userManager != null &&
            userManager.isUserUnlocked()) {

            synchronized (NetHudSettings.class) {
                if (!migrationChecked) {
                    device.moveSharedPreferencesFrom(
                            app,
                            PREFS);

                    migrationChecked = true;
                }
            }
        }

        return device.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE);
    }

    // Absent on upgrade: preserve the original dashboard/HUD lifecycle.
    // A user-requested foreground session can also run without an overlay.
    private static final String MONITORING = "monitoring_mode";
    private static final int PAUSED = 1;
    private static final int FOREGROUND = 2;

    boolean isMonitoringPaused() {
        return prefs.getInt(MONITORING, 0) == PAUSED;
    }

    boolean wantsForeground() {
        return prefs.getInt(MONITORING, 0) == FOREGROUND;
    }

    void setMonitoringPaused(boolean paused) {
        prefs.edit().putInt(MONITORING, paused ? PAUSED : FOREGROUND).apply();
    }

    public boolean isHudVisible() {
        return prefs.getBoolean("hud_visible", true);
    }

    public void setHudVisible(boolean value) {
        prefs.edit().putBoolean("hud_visible", value).apply();
    }

    public boolean isChartRx() {
        return prefs.getBoolean("chart_rx", true);
    }

    public void setChartRx(boolean value) {
        prefs.edit()
                .putBoolean("chart_rx", value)
                .apply();
    }

    public boolean isChartTx() {
        return prefs.getBoolean("chart_tx", true);
    }

    public void setChartTx(boolean value) {
        prefs.edit()
                .putBoolean("chart_tx", value)
                .apply();
    }

    public boolean isChartLatency() {
        return prefs.getBoolean("chart_latency", true);
    }

    public void setChartLatency(boolean value) {
        prefs.edit()
                .putBoolean("chart_latency", value)
                .apply();
    }

    public boolean isShowCpuDiag() {
        return prefs.getBoolean("show_cpu_diag", true);
    }

    public void setShowCpuDiag(boolean value) {
        prefs.edit()
                .putBoolean("show_cpu_diag", value)
                .apply();
    }

    public boolean isAutostartEnabled() {
        return prefs.getBoolean("autostart", true);
    }

    public void setAutostartEnabled(boolean value) {
        prefs.edit().putBoolean("autostart", value).apply();
    }

    public String getUiLanguageId() {
        return prefs.getString(
                "ui_language",
                UiConfig.LANGUAGE_SYSTEM);
    }

    public void setUiLanguageId(
            String languageId) {

        prefs.edit()
                .putString(
                        "ui_language",
                        languageId != null
                                ? languageId
                                : UiConfig.LANGUAGE_SYSTEM)
                .apply();
    }

    public String getUiThemeId() {
        return prefs.getString(
                "ui_theme",
                Themes.ID_DARK);
    }

    public void setUiThemeId(
            String themeId) {

        prefs.edit()
                .putString(
                        "ui_theme",
                        themeId != null
                                ? themeId
                                : Themes.ID_DARK)
                .apply();
    }

    public UiConfig getUiConfig() {
        return new UiConfig(
                getUiLanguageId(),
                getUiThemeId());
    }

    public boolean isLargeRateBits() {
        return prefs.getBoolean("large_rate_bits", false);
    }

    public void setLargeRateBits(boolean value) {
        prefs.edit().putBoolean("large_rate_bits", value).apply();
    }

    public boolean isRxEnabled() {
        return prefs.getBoolean("show_rx", true);
    }

    public void setRxEnabled(boolean value) {
        prefs.edit().putBoolean("show_rx", value).apply();
    }

    public boolean isTxEnabled() {
        return prefs.getBoolean("show_tx", true);
    }

    public void setTxEnabled(boolean value) {
        prefs.edit().putBoolean("show_tx", value).apply();
    }

    public boolean isLatencyEnabled() {
        return prefs.getBoolean("show_latency", true);
    }

    public void setLatencyEnabled(boolean value) {
        prefs.edit().putBoolean("show_latency", value).apply();
    }

    public float getFontSize() {
        return prefs.getFloat("font_size", 14.0f);
    }

    public void setFontSize(float value) {
        prefs.edit().putFloat("font_size", value).apply();
    }

    public int getHudTextColor() {
        return HudColors.normalize(
                prefs.getInt("hud_text_color", HudColors.DEFAULT));
    }

    public void setHudTextColor(int value) {
        prefs.edit()
                .putInt("hud_text_color", HudColors.normalize(value))
                .apply();
    }

    public int getX(boolean landscape) {
        return prefs.getInt(
                landscape ? "x_landscape" : "x_portrait",
                0);
    }

    public int getY(boolean landscape) {
        return prefs.getInt(
                landscape ? "y_landscape" : "y_portrait",
                40);
    }

    public void setPosition(
            boolean landscape,
            int x,
            int y) {

        prefs.edit()
                .putInt(
                        landscape ? "x_landscape" : "x_portrait",
                        x)
                .putInt(
                        landscape ? "y_landscape" : "y_portrait",
                        y)
                .apply();
    }

    public HudConfig getConfig() {
        return new HudConfig(
                isHudVisible(),
                isRxEnabled(),
                isTxEnabled(),
                isLatencyEnabled(),
                getFontSize(),
                getHudTextColor(),
                getX(false),
                getY(false),
                getX(true),
                getY(true),
                isLargeRateBits());
    }

    public void resetPosition(boolean landscape) {
        setPosition(landscape, 0, 40);
    }
}
