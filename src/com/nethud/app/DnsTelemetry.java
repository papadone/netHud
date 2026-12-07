package com.nethud.app;

import java.util.Arrays;

final class DnsTelemetry {

    static final long STATS_WINDOW_MS = 60_000L;

    /*
     * Сырые DNS-события сохраняем отдельно от WEB history.
     *
     * 512 событий дают примерно 25-70 минут истории
     * при текущем интервале DNS 3-10 секунд.
     */
    private static final int HISTORY_SIZE = 512;

    private final long[] times =
            new long[HISTORY_SIZE];

    private final int[] targetIndices =
            new int[HISTORY_SIZE];

    private final long[] latencies =
            new long[HISTORY_SIZE];

    private final long[] latest =
            new long[DnsProbe.targetCount()];

    private final long[] p50 =
            new long[DnsProbe.targetCount()];

    private final int[] successPercent =
            new int[DnsProbe.targetCount()];

    private final int[] windowSamples =
            new int[DnsProbe.targetCount()];

    private final int[] windowLosses =
            new int[DnsProbe.targetCount()];

    private final long[] sortScratch =
            new long[HISTORY_SIZE];

    private int pos;
    private int count;

    DnsTelemetry() {
        reset();
    }

    void reset() {
        pos = 0;
        count = 0;

        Arrays.fill(
                latest,
                NetSnapshot.RESPONSE_UNKNOWN);

        Arrays.fill(
                p50,
                NetSnapshot.RESPONSE_UNKNOWN);

        Arrays.fill(
                successPercent,
                -1);

        Arrays.fill(
                windowSamples,
                0);

        Arrays.fill(
                windowLosses,
                0);
    }

    void record(
            long now,
            int targetIndex,
            long latency) {

        if (!validTarget(targetIndex)) {
            return;
        }

        times[pos] = now;
        targetIndices[pos] = targetIndex;
        latencies[pos] = latency;

        pos =
                (pos + 1)
                % HISTORY_SIZE;

        if (count < HISTORY_SIZE) {
            count++;
        }

        latest[targetIndex] =
                latency;

        recomputeWindow(now);
    }

    long latest(int targetIndex) {
        if (!validTarget(targetIndex)) {
            return NetSnapshot.RESPONSE_UNKNOWN;
        }

        return latest[targetIndex];
    }

    long p50(int targetIndex) {
        if (!validTarget(targetIndex)) {
            return NetSnapshot.RESPONSE_UNKNOWN;
        }

        return p50[targetIndex];
    }

    int successPercent(int targetIndex) {
        if (!validTarget(targetIndex)) {
            return -1;
        }

        return successPercent[targetIndex];
    }

    int windowSamples(int targetIndex) {
        if (!validTarget(targetIndex)) {
            return 0;
        }

        return windowSamples[targetIndex];
    }

    int windowLosses(int targetIndex) {
        if (!validTarget(targetIndex)) {
            return 0;
        }

        return windowLosses[targetIndex];
    }

    private void recomputeWindow(long now) {
        Arrays.fill(
                windowSamples,
                0);

        Arrays.fill(
                windowLosses,
                0);

        Arrays.fill(
                successPercent,
                -1);

        Arrays.fill(
                p50,
                NetSnapshot.RESPONSE_UNKNOWN);

        for (int target = 0;
             target < DnsProbe.targetCount();
             target++) {

            int successful = 0;

            for (int offset = 0;
                 offset < count;
                 offset++) {

                int index =
                        pos - 1 - offset;

                if (index < 0) {
                    index += HISTORY_SIZE;
                }

                long age =
                        now - times[index];

                if (age < 0L) {
                    continue;
                }

                if (age > STATS_WINDOW_MS) {
                    break;
                }

                if (targetIndices[index] !=
                        target) {

                    continue;
                }

                windowSamples[target]++;

                long latency =
                        latencies[index];

                if (latency >= 0L) {
                    sortScratch[
                            successful++] =
                            latency;

                } else if (latency ==
                        NetSnapshot.RESPONSE_LOSS) {

                    windowLosses[target]++;
                }
            }

            int samples =
                    windowSamples[target];

            if (samples > 0) {
                successPercent[target] =
                        (successful * 100 +
                         samples / 2)
                        / samples;
            }

            if (successful > 0) {
                Arrays.sort(
                        sortScratch,
                        0,
                        successful);

                int middle =
                        successful / 2;

                if ((successful & 1) != 0) {
                    p50[target] =
                            sortScratch[middle];

                } else {
                    long lower =
                            sortScratch[
                                    middle - 1];

                    long upper =
                            sortScratch[middle];

                    p50[target] =
                            lower +
                            (upper - lower)
                            / 2L;
                }
            }
        }
    }

    private boolean validTarget(
            int targetIndex) {

        return targetIndex >= 0 &&
                targetIndex <
                        DnsProbe.targetCount();
    }
}
