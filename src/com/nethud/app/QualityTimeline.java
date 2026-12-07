package com.nethud.app;

/** Quality-band backfill over the production graph ring. */
final class QualityTimeline {
    private QualityTimeline() { }

    static void backfillRate(long[] times, int[] quality, int[] nonRateQuality,
            boolean[] rateEligible, int cursor, int count, long from, int rateState) {
        if (from <= 0L) return;
        for (int back = 1; back <= Math.min(count, times.length); back++) {
            int index = (cursor - back + times.length) % times.length;
            if (times[index] == 0L || times[index] < from) break;
            if (!rateEligible[index]) break;
            quality[index] = combine(rateState, nonRateQuality[index]);
        }
    }

    static int combine(int rateState, int nonRateQuality) {
        if (nonRateQuality == QualityClassifier.ERROR) return QualityClassifier.ERROR;
        if (rateState == FlowStabilityMonitor.FREEZE) return QualityClassifier.FREEZE;
        if (rateState == FlowStabilityMonitor.UNSTABLE) return QualityClassifier.WARNING;
        return nonRateQuality;
    }

    static void backfillProbe(long[] times, int[] quality, int[] nonRateQuality,
            boolean[] rateEligible, int[] stability, int cursor, int count,
            long fromTime, int verdict) {
        if (fromTime <= 0L) {
            return;
        }

        int steps =
                Math.min(
                        count,
                        times.length);

        for (int back = 1;
             back <= steps;
             back++) {

            int index =
                    (cursor -
                     back +
                     times.length)
                    % times.length;

            if (times[index] == 0L ||
                times[index] < fromTime) {

                break;
            }

            if (quality[index] == QualityClassifier.ERROR ||
                    stability[index] == NetHistorySnapshot.STABILITY_NO_INTERNET) break;
            if (quality[index] == QualityClassifier.UNKNOWN && !rateEligible[index]) break;

            // Keep the independent probe component for future rate backfill too.
            nonRateQuality[index] = verdict;
            int rate = rateEligible[index] && stability[index] == NetHistorySnapshot.STABILITY_FREEZE
                    ? FlowStabilityMonitor.FREEZE
                    : rateEligible[index] && stability[index] == NetHistorySnapshot.STABILITY_UNSTABLE
                            ? FlowStabilityMonitor.UNSTABLE : FlowStabilityMonitor.NORMAL;
            quality[index] = combine(rate, verdict);
        }
    }

}
