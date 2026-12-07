package com.nethud.app;

/**
 * Неизменяемый снимок настроек интерфейса.
 */
public final class UiConfig {

    public static final String LANGUAGE_SYSTEM = "system";
    public static final String LANGUAGE_RU = "ru";
    public static final String LANGUAGE_EN = "en";

    public final String languageId;
    public final String themeId;

    public UiConfig(
            String languageId,
            String themeId) {

        this.languageId =
                languageId != null
                        ? languageId
                        : LANGUAGE_SYSTEM;

        this.themeId =
                themeId != null
                        ? themeId
                        : Themes.ID_DARK;
    }
}
