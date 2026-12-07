package com.nethud.app;

public final class PollingIntervals {

    private PollingIntervals() {}

    // existing application loops
    public static final long DASHBOARD_MS = 500L;
    public static final long NET_MONITOR_MS = 500L;
    public static final long HUD_MS = 500L;

    // display
    public static final long DISPLAY_INTERVAL_MS = 2000L;

    // classifier
    public static final long CLASSIFIER_INTERVAL_MS = 6000L;

    // ping
    public static final long PING_ACTIVE_INTERVAL_MS = 1000L;
    public static final long PING_IDLE_INTERVAL_MS = 4000L;

    // DNS
    public static final long DNS_ACTIVE_MIN_MS = 3000L;
    public static final long DNS_ACTIVE_MAX_MS = 5000L;

    public static final long DNS_IDLE_MIN_MS = 7000L;
    public static final long DNS_IDLE_MAX_MS = 10000L;

    // WEB
    public static final long WEB_ACTIVE_INTERVAL_MS = 2000L;
    public static final long WEB_IDLE_INTERVAL_MS = 4000L;
}
