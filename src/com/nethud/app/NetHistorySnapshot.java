package com.nethud.app;

public final class NetHistorySnapshot {

    public static final long PING_NO_SAMPLE =
            Long.MIN_VALUE;

    public static final int STABILITY_UNKNOWN = 0;
    public static final int STABILITY_STABLE = 1;
    public static final int STABILITY_UNSTABLE = 2;
    public static final int STABILITY_FREEZE = 3;
    public static final int STABILITY_NO_RESPONSE = 4;
    public static final int STABILITY_NO_INTERNET = 5;

    public static final NetHistorySnapshot EMPTY =
            new NetHistorySnapshot(0);

    public final long[] times;
    public final double[] rx;
    public final double[] tx;
    public final long[] ping;
    public final boolean[] pingMeasured;
    public final boolean[] pingFailed;
    /*
     * stability — состояние только RX/TX-потока.
     * probeState — состояние только WEB-проб.
     */
    public final int[] stability;
    public final int[] probeState;
    public final int[] stabilityAlpha;
    public final boolean[] noResponse;
    /*
     * quality — вердикт QualityClassifier на момент семпла.
     * Источник второго графика (этап 3).
     */
    public final int[] quality;

    public long pingMedian = -1;
    public long pingReference = -1;

    private int count;

    NetHistorySnapshot(int capacity) {
        int safeCapacity =
                Math.max(0, capacity);

        times = new long[safeCapacity];
        rx = new double[safeCapacity];
        tx = new double[safeCapacity];
        ping = new long[safeCapacity];
        pingMeasured = new boolean[safeCapacity];
        pingFailed = new boolean[safeCapacity];
        stability = new int[safeCapacity];
        probeState = new int[safeCapacity];
        stabilityAlpha = new int[safeCapacity];
        noResponse = new boolean[safeCapacity];
        quality = new int[safeCapacity];
    }

    void setSizeAndStats(
            int count,
            long pingMedian,
            long pingReference) {

        this.count =
                Math.max(
                        0,
                        Math.min(
                                count,
                                times.length));

        this.pingMedian = pingMedian;
        this.pingReference = pingReference;
    }

    public int size() {
        return count;
    }
}
