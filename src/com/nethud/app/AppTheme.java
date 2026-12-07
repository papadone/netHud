package com.nethud.app;

/**
 * Неизменяемая семантическая палитра интерфейса.
 *
 * Поля описывают назначение цвета, а не конкретный виджет.
 */
public final class AppTheme {

    public final int background;
    public final int surface;
    public final int textPrimary;
    public final int textSecondary;
    public final int rx;
    public final int tx;
    public final int noResponse;
    public final int divider;
    public final int danger;

    public final int semanticOk;
    public final int semanticWarning;
    public final int semanticError;
    public final int semanticInfo;
    public final int semanticNoData;
    public final int semanticNoSignal;

    public final int controlBorder;
    public final int statusOn;
    public final int statusOff;
    public final int switchKnobOn;

    public AppTheme(
            int background,
            int surface,
            int textPrimary,
            int textSecondary,
            int rx,
            int tx,
            int noResponse,
            int divider,
            int danger,
            int semanticOk,
            int semanticWarning,
            int semanticError,
            int semanticInfo,
            int semanticNoData,
            int semanticNoSignal,
            int controlBorder,
            int statusOn,
            int statusOff,
            int switchKnobOn) {

        this.background = background;
        this.surface = surface;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.rx = rx;
        this.tx = tx;
        this.noResponse = noResponse;
        this.divider = divider;
        this.danger = danger;

        this.semanticOk = semanticOk;
        this.semanticWarning = semanticWarning;
        this.semanticError = semanticError;
        this.semanticInfo = semanticInfo;
        this.semanticNoData = semanticNoData;
        this.semanticNoSignal = semanticNoSignal;

        this.controlBorder = controlBorder;
        this.statusOn = statusOn;
        this.statusOff = statusOff;
        this.switchKnobOn = switchKnobOn;
    }
}
