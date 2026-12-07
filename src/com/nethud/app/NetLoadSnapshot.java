package com.nethud.app;

public final class NetLoadSnapshot {

    public static final NetLoadSnapshot EMPTY =
            new NetLoadSnapshot(0L, 0, 0, 0, 0, -1, 0, 0, 0, 0);

    public final long windowMs;
    public final double cpuMsPerMinute;
    public final double cyclesPerMinute;
    public final double pingsPerMinute;

    /*
     * Раскладка «куда уходит лимит»:
     * доля всей SoC, самое загруженное ядро
     * и разбивка по потокам, всё в мс/мин.
     */
    public final double socPercent;
    public final int topCore;
    public final double topCorePercent;
    public final double mainMsPerMinute;
    public final double probeMsPerMinute;
    public final double otherMsPerMinute;

    public NetLoadSnapshot(
            long windowMs,
            double cpuMsPerMinute,
            double cyclesPerMinute,
            double pingsPerMinute,
            double socPercent,
            int topCore,
            double topCorePercent,
            double mainMsPerMinute,
            double probeMsPerMinute,
            double otherMsPerMinute) {

        this.windowMs = windowMs;
        this.cpuMsPerMinute = cpuMsPerMinute;
        this.cyclesPerMinute = cyclesPerMinute;
        this.pingsPerMinute = pingsPerMinute;
        this.socPercent = socPercent;
        this.topCore = topCore;
        this.topCorePercent = topCorePercent;
        this.mainMsPerMinute = mainMsPerMinute;
        this.probeMsPerMinute = probeMsPerMinute;
        this.otherMsPerMinute = otherMsPerMinute;
    }
}
