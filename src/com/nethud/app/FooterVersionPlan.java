package com.nethud.app;

/** Chooses the visible version label from the measured footer cell width. */
final class FooterVersionPlan {
    private FooterVersionPlan() { }
    static String select(String full, String shortLabel, float fullWidth, int availableWidth) {
        return fullWidth > availableWidth ? shortLabel : full;
    }
}
