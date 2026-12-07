package com.nethud.app;

/**
 * Действия, которые DashboardView делегирует Activity.
 */
public interface DashboardHost {

    void requestOverlayPermission();

    void openUiSettings();

    void recreateUi();
}
