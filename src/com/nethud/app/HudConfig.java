package com.nethud.app;

public final class HudConfig {

    public final boolean hudVisible;
    public final boolean rxEnabled;
    public final boolean txEnabled;
    public final boolean latencyEnabled;

    public final boolean largeRateBits;
    public final float fontSize;
    public final int textColor;

    public final int portraitX;
    public final int portraitY;
    public final int landscapeX;
    public final int landscapeY;

    public HudConfig(
            boolean hudVisible,
            boolean rxEnabled,
            boolean txEnabled,
            boolean latencyEnabled,
            float fontSize,
            int portraitX,
            int portraitY,
            int landscapeX,
            int landscapeY) {

        this(hudVisible, rxEnabled, txEnabled, latencyEnabled,
                fontSize, HudColors.DEFAULT,
                portraitX, portraitY, landscapeX, landscapeY);
    }

    public HudConfig(
            boolean hudVisible,
            boolean rxEnabled,
            boolean txEnabled,
            boolean latencyEnabled,
            float fontSize,
            int textColor,
            int portraitX,
            int portraitY,
            int landscapeX,
            int landscapeY) {

        this(hudVisible, rxEnabled, txEnabled, latencyEnabled, fontSize, textColor,
                portraitX, portraitY, landscapeX, landscapeY, false);
    }

    public HudConfig(
            boolean hudVisible,
            boolean rxEnabled,
            boolean txEnabled,
            boolean latencyEnabled,
            float fontSize,
            int textColor,
            int portraitX,
            int portraitY,
            int landscapeX,
            int landscapeY,
            boolean largeRateBits) {

        this.largeRateBits = largeRateBits;
        this.hudVisible = hudVisible;
        this.rxEnabled = rxEnabled;
        this.txEnabled = txEnabled;
        this.latencyEnabled = latencyEnabled;
        this.fontSize = fontSize;
        this.textColor = HudColors.normalize(textColor);

        this.portraitX = portraitX;
        this.portraitY = portraitY;

        this.landscapeX = landscapeX;
        this.landscapeY = landscapeY;
    }

    public int x(boolean landscape) {
        return landscape
                ? landscapeX
                : portraitX;
    }

    public int y(boolean landscape) {
        return landscape
                ? landscapeY
                : portraitY;
    }
}
