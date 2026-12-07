package com.nethud.app;

/**
 * S5 STAB-5.3: окно нормализованных Reachability evidence.
 *
 * WEB и direct DNS хранятся per-target.
 * Один отказавший DNS resolver не представляет весь DNS sensor class.
 * TCP connection refused хранится как положительное evidence пути,
 * но не как числовой WEB TTFB.
 *
 * Здесь намеренно нет решения OK/DEGRADED/DEAD:
 * полевые N_dead, target-health и DEGRADED thresholds
 * не должны появляться без данных.
 */
final class ReachabilityEvidence {

    static final long ACTIVE_MAX_AGE_MS = 10_000L;
    static final long RETENTION_MAX_AGE_MS = 30_000L;

    static final int OUTCOME_NONE = 0;
    static final int OUTCOME_OK = 1;
    static final int OUTCOME_CENSORED = 2;
    static final int OUTCOME_ERROR = 3;
    static final int OUTCOME_REACHABLE_ERROR = 4;

    private final long[] webTimes =
            new long[ResponseProbe.targetCount()];

    private final int[] webOutcomes =
            new int[ResponseProbe.targetCount()];

    private final long[] directDnsTimes =
            new long[DnsProbe.targetCount()];

    private final int[] directDnsOutcomes =
            new int[DnsProbe.targetCount()];

    private long systemTime;
    private boolean physicalAvailable;
    private boolean validated;

    ReachabilityEvidence() {
        reset();
    }

    void reset() {
        for (int i = 0;
             i < webTimes.length;
             i++) {

            webTimes[i] = -1L;
            webOutcomes[i] = OUTCOME_NONE;
        }

        for (int i = 0;
             i < directDnsTimes.length;
             i++) {

            directDnsTimes[i] = -1L;
            directDnsOutcomes[i] = OUTCOME_NONE;
        }

        systemTime = -1L;
        physicalAvailable = false;
        validated = false;

    }

    void recordSystem(
            long now,
            boolean physicalAvailable,
            boolean validated) {

        systemTime = now;
        this.physicalAvailable = physicalAvailable;
        this.validated = validated;
    }

    void recordWeb(
            long now,
            int targetIndex,
            int outcome) {

        if (targetIndex < 0 ||
            targetIndex >= webTimes.length) {

            return;
        }

        webTimes[targetIndex] = now;
        webOutcomes[targetIndex] = outcome;
    }

    void recordDirectDns(
            long now,
            int targetIndex,
            int outcome) {

        if (targetIndex < 0 ||
            targetIndex >= directDnsTimes.length) {

            return;
        }

        directDnsTimes[targetIndex] = now;
        directDnsOutcomes[targetIndex] = outcome;
    }

    boolean isFresh(
            long now,
            long maxAgeMs) {

        long latest =
                latestEvidenceTime();

        return latest >= 0L &&
                now >= latest &&
                now - latest < maxAgeMs;
    }

    long ageMs(long now) {
        long latest =
                latestEvidenceTime();

        if (latest < 0L ||
            now < latest) {

            return -1L;
        }

        return now - latest;
    }

    boolean hasSystemEvidence() {
        return systemTime >= 0L;
    }

    boolean isPhysicalAvailable() {
        return physicalAvailable;
    }

    boolean isValidated() {
        return validated;
    }

    int freshWebOkCount(
            long now,
            long maxAgeMs) {

        return freshWebCount(
                now,
                maxAgeMs,
                OUTCOME_OK);
    }

    int freshWebReachableErrorCount(
            long now,
            long maxAgeMs) {

        return freshWebCount(
                now,
                maxAgeMs,
                OUTCOME_REACHABLE_ERROR);
    }

    int freshWebPositiveCount(
            long now,
            long maxAgeMs) {

        return freshWebOkCount(
                now,
                maxAgeMs)
                + freshWebReachableErrorCount(
                        now,
                        maxAgeMs);
    }

    int freshWebNegativeCount(
            long now,
            long maxAgeMs) {

        int count = 0;

        for (int i = 0;
             i < webTimes.length;
             i++) {

            if (!isTimeFresh(
                    webTimes[i],
                    now,
                    maxAgeMs)) {

                continue;
            }

            int outcome =
                    webOutcomes[i];

            if (outcome == OUTCOME_CENSORED ||
                outcome == OUTCOME_ERROR) {

                count++;
            }
        }

        return count;
    }

    int freshWebCensoredCount(
            long now,
            long maxAgeMs) {

        return freshWebCount(
                now,
                maxAgeMs,
                OUTCOME_CENSORED);
    }

    int freshDirectDnsOutcome(
            long now,
            long maxAgeMs) {

        long latestTime = -1L;
        int latestOutcome = OUTCOME_NONE;

        for (int i = 0;
             i < directDnsTimes.length;
             i++) {

            long time = directDnsTimes[i];

            if (isTimeFresh(
                    time,
                    now,
                    maxAgeMs) &&
                time > latestTime) {

                latestTime = time;
                latestOutcome =
                        directDnsOutcomes[i];
            }
        }

        return latestOutcome;
    }

    int freshDirectDnsOkCount(
            long now,
            long maxAgeMs) {

        return freshDirectDnsCount(
                now,
                maxAgeMs,
                OUTCOME_OK);
    }

    int freshDirectDnsNegativeCount(
            long now,
            long maxAgeMs) {

        int count = 0;

        for (int i = 0;
             i < directDnsTimes.length;
             i++) {

            if (!isTimeFresh(
                    directDnsTimes[i],
                    now,
                    maxAgeMs)) {

                continue;
            }

            int outcome =
                    directDnsOutcomes[i];

            if (outcome == OUTCOME_CENSORED ||
                outcome == OUTCOME_ERROR) {

                count++;
            }
        }

        return count;
    }

    int freshDirectDnsCensoredCount(
            long now,
            long maxAgeMs) {

        return freshDirectDnsCount(
                now,
                maxAgeMs,
                OUTCOME_CENSORED);
    }

    private int freshWebCount(
            long now,
            long maxAgeMs,
            int requiredOutcome) {

        int count = 0;

        for (int i = 0;
             i < webTimes.length;
             i++) {

            if (webOutcomes[i] == requiredOutcome &&
                isTimeFresh(
                        webTimes[i],
                        now,
                        maxAgeMs)) {

                count++;
            }
        }

        return count;
    }

    private int freshDirectDnsCount(
            long now,
            long maxAgeMs,
            int requiredOutcome) {

        int count = 0;

        for (int i = 0;
             i < directDnsTimes.length;
             i++) {

            if (directDnsOutcomes[i] == requiredOutcome &&
                isTimeFresh(
                        directDnsTimes[i],
                        now,
                        maxAgeMs)) {

                count++;
            }
        }

        return count;
    }

    private long latestEvidenceTime() {
        long latest =
                systemTime;

        for (long time : directDnsTimes) {
            if (time > latest) {
                latest = time;
            }
        }

        for (long time : webTimes) {
            if (time > latest) {
                latest = time;
            }
        }

        return latest;
    }

    private static boolean isTimeFresh(
            long time,
            long now,
            long maxAgeMs) {

        return time >= 0L &&
                now >= time &&
                now - time < maxAgeMs;
    }

    static int outcome(
            long latency,
            boolean deadline) {

        if (latency >= 0L) {
            return OUTCOME_OK;
        }

        return deadline
                ? OUTCOME_CENSORED
                : OUTCOME_ERROR;
    }

    static int webOutcome(
            long latency,
            boolean deadline,
            boolean pathReachable) {

        if (latency >= 0L) {
            return OUTCOME_OK;
        }

        if (deadline) {
            return OUTCOME_CENSORED;
        }

        return pathReachable
                ? OUTCOME_REACHABLE_ERROR
                : OUTCOME_ERROR;
    }

    static String outcomeName(int outcome) {
        switch (outcome) {
            case OUTCOME_OK:
                return "OK";

            case OUTCOME_CENSORED:
                return "CENSORED";

            case OUTCOME_ERROR:
                return "ERROR";

            case OUTCOME_REACHABLE_ERROR:
                return "REACHABLE_ERROR";

            case OUTCOME_NONE:
            default:
                return "NONE";
        }
    }
}
