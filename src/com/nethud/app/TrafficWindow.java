package com.nethud.app;

/** Counter-based production windows, independent of Android. */
final class TrafficWindow {
    static final long DISPLAY_RATE_WINDOW_MS = 2_000L;
    static final long QUALITY_RATE_WINDOW_MS = 6_000L;
    static final long QUALITY_RATE_MIN_WINDOW_MS = 4_000L;

    final long[] physicalTimes = new long[32];
    final long[] physicalRx = new long[32];
    final long[] physicalTx = new long[32];

    private int physicalPos;
    private int physicalCount;

    double lastPhysicalRxDisplayRate;
    double lastPhysicalTxDisplayRate;
    private boolean havePhysicalRxDisplayRate;
    private boolean havePhysicalTxDisplayRate;

    void addPhysicalSample(
            long time,
            long rx,
            long tx) {

        if (rx < 0L || tx < 0L) {
            // A missing direction invalidates the pair and ends this segment.
            resetPhysicalWindow(true);
            return;
        }

        physicalTimes[physicalPos] = time;
        physicalRx[physicalPos] = rx;
        physicalTx[physicalPos] = tx;

        physicalPos =
                (physicalPos + 1)
                % physicalTimes.length;

        if (physicalCount <
                physicalTimes.length) {

            physicalCount++;
        }
    }

    double physicalWindowRate(
            long[] bytes,
            long now,
            long windowMs,
            long minimumWindowMs) {

        if (physicalCount < 2) {
            return Double.NaN;
        }

        int newest =
                (physicalPos - 1 +
                 physicalTimes.length)
                % physicalTimes.length;

        int oldest = newest;
        long age = 0;

        for (int i = 1;
             i < physicalCount;
             i++) {

            int index =
                    (newest - i +
                     physicalTimes.length)
                    % physicalTimes.length;

            long candidateAge =
                    now - physicalTimes[index];

            if (candidateAge <= 0) {
                continue;
            }

            if (candidateAge <= windowMs) {
                oldest = index;
                age = candidateAge;
            } else {
                break;
            }
        }

        if (oldest == newest ||
            age <= 0L ||
            age < minimumWindowMs) {

            return Double.NaN;
        }

        if (bytes[newest] < 0L || bytes[oldest] < 0L) {
            return Double.NaN;
        }

        long delta =
                bytes[newest] -
                bytes[oldest];

        if (delta < 0) {
            return Double.NaN;
        }

        return delta * 1000.0 / age;
    }

    double displayPhysicalRate(
            double measuredRate,
            boolean rx,
            boolean pathPresent) {

        if (!pathPresent) {
            if (rx) {
                lastPhysicalRxDisplayRate = 0.0;
                havePhysicalRxDisplayRate = true;
            } else {
                lastPhysicalTxDisplayRate = 0.0;
                havePhysicalTxDisplayRate = true;
            }

            return 0.0;
        }

        if (Double.isFinite(measuredRate)) {
            if (rx) {
                lastPhysicalRxDisplayRate = measuredRate;
                havePhysicalRxDisplayRate = true;
            } else {
                lastPhysicalTxDisplayRate = measuredRate;
                havePhysicalTxDisplayRate = true;
            }

            return measuredRate;
        }

        if (rx) {
            return havePhysicalRxDisplayRate
                    ? lastPhysicalRxDisplayRate
                    : 0.0;
        }

        return havePhysicalTxDisplayRate
                ? lastPhysicalTxDisplayRate
                : 0.0;
    }

    void resetPhysicalWindow() {
        resetPhysicalWindow(false);
    }

    void resetPhysicalWindow(
            boolean clearDisplayRates) {

        physicalPos = 0;
        physicalCount = 0;

        if (clearDisplayRates) {
            lastPhysicalRxDisplayRate = 0.0;
            lastPhysicalTxDisplayRate = 0.0;
            havePhysicalRxDisplayRate = false;
            havePhysicalTxDisplayRate = false;
        }
    }

}
