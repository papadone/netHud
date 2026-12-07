package com.nethud.app;

/**
 * Встроенные темы приложения.
 *
 * Новая тема добавляется здесь как новая AppTheme.
 * Остальной UI продолжает работать с одной и той же моделью.
 */
public final class Themes {

    public static final String ID_DARK = "dark";
    public static final String ID_AMOLED = "amoled";
    public static final String ID_LIGHT = "light";

    public static final AppTheme DARK =
            new AppTheme(
                    0xFF0D0F12, // background
                    0xFF181B20, // surface
                    0xFFF5F7FA, // textPrimary
                    0xFF8F96A1, // textSecondary
                    0xFF5F9FFF, // rx
                    0xFFB19CD6, // tx
                    0xFFE5AC5B, // noResponse
                    0xFF16191E, // divider
                    0xFFFF6B6B, // danger
                    0xFFC5FF92, // semanticOk
                    0xFFD9C36A, // semanticWarning
                    0xFFE14400, // semanticError
                    0xFF0098FF, // semanticInfo
                    0xFFFF75FF, // semanticNoData
                    0xFF797979, // semanticNoSignal
                    0xFF1C2027, // controlBorder
                    0xFF7ECB9D, // statusOn
                    0xFFD37777, // statusOff
                    0xFFFFFFFF  // switchKnobOn
            );

    public static final AppTheme AMOLED =
            new AppTheme(
                    0xFF000000, // background
                    0xFF0B0C0E, // surface
                    0xFFF5F7FA, // textPrimary
                    0xFF9299A4, // textSecondary
                    0xFF5F9FFF, // rx
                    0xFFB19CD6, // tx
                    0xFFE5AC5B, // noResponse
                    0xFF17191D, // divider
                    0xFFFF6B6B, // danger
                    0xFFC5FF92, // semanticOk
                    0xFFD9C36A, // semanticWarning
                    0xFFE14400, // semanticError
                    0xFF0098FF, // semanticInfo
                    0xFFFF75FF, // semanticNoData
                    0xFF797979, // semanticNoSignal
                    0xFF252932, // controlBorder
                    0xFF7ECB9D, // statusOn
                    0xFFD37777, // statusOff
                    0xFFFFFFFF  // switchKnobOn
            );

    public static final AppTheme LIGHT =
            new AppTheme(
                    0xFFF5F7FA, // background
                    0xFFFFFFFF, // surface
                    0xFF15181D, // textPrimary
                    0xFF656D79, // textSecondary
                    0xFF2F70D0, // rx
                    0xFF7254A8, // tx
                    0xFFA86611, // noResponse
                    0xFFD9DEE5, // divider
                    0xFFC43D49, // danger
                    0xFF4E9966, // semanticOk
                    0xFFA78E32, // semanticWarning
                    0xFFB95D64, // semanticError
                    0xFF4E78B7, // semanticInfo
                    0xFF6E7783, // semanticNoData
                    0xFF3D98A7, // semanticNoSignal
                    0xFFC6CDD6, // controlBorder
                    0xFF218A57, // statusOn
                    0xFFC25555, // statusOff
                    0xFFFFFFFF  // switchKnobOn
            );

    private Themes() {
    }

    public static AppTheme defaultTheme() {
        return DARK;
    }

    public static AppTheme resolve(
            String themeId) {

        if (ID_AMOLED.equals(themeId)) {
            return AMOLED;
        }


        if (ID_DARK.equals(themeId)) {
            return DARK;
        }

        if (ID_LIGHT.equals(themeId)) {
            return LIGHT;
        }

        return defaultTheme();
    }
}
