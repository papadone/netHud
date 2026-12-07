package com.nethud.app;

/**
 * S5 STAB-5: текущее состояние доступности внешнего интернета.
 *
 * Историю этот класс не хранит. Решение строится только по свежим
 * evidence и текущему признаку активного агрегатного трафика.
 */
final class ReachabilityClassifier {

    static final int UNKNOWN = 0;
    static final int OK = 1;
    static final int DEGRADED = 2;
    static final int DEAD = 3;

    private ReachabilityClassifier() {
    }

    static int classify(
            ReachabilityEvidence evidence,
            long now,
            long maxAgeMs,
            boolean trafficActive,
            boolean observerValid) {

        if (!observerValid) {
            return UNKNOWN;
        }

        /*
         * Явное отсутствие физической сети не требует probe quorum.
         */
        if (evidence.hasSystemEvidence() &&
            !evidence.isPhysicalAvailable()) {

            return DEAD;
        }

        if (!evidence.isFresh(
                now,
                maxAgeMs)) {

            return UNKNOWN;
        }

        int webPositive =
                evidence.freshWebPositiveCount(
                        now,
                        maxAgeMs);

        int webNegative =
                evidence.freshWebNegativeCount(
                        now,
                        maxAgeMs);

        int dnsPositive =
                evidence.freshDirectDnsOkCount(
                        now,
                        maxAgeMs);

        int dnsNegative =
                evidence.freshDirectDnsNegativeCount(
                        now,
                        maxAgeMs);

        boolean validated =
                evidence.isValidated();

        boolean externalPositive =
                webPositive > 0 ||
                dnsPositive > 0;

        boolean hasPositive =
                externalPositive ||
                validated;

        /*
         * DEAD:
         *
         * - отказали минимум две WEB-цели;
         * - есть подтверждение другим классом:
         *   direct DNS либо снятый VALIDATED;
         * - свежего положительного evidence нет;
         * - реальный агрегатный трафик не продолжает идти.
         *
         * Одна плохая цель DEAD объявить не может.
         */
        boolean allWebTargetsFailed =
                webNegative >=
                        ResponseProbe.targetCount();

        boolean deadQuorum =
                webNegative >= 2 &&
                (dnsNegative >= 1 ||
                 !validated);

        /*
         * Android VALIDATED иногда остаётся установленным,
         * хотя подключение к Wi-Fi/LTE уже не даёт выхода
         * в интернет. Полный отказ всех независимых WEB-целей
         * сильнее этого устаревшего системного флага.
         */
        if (!trafficActive &&
            !externalPositive &&
            allWebTargetsFailed) {

            return DEAD;
        }

        if (!trafficActive &&
            !hasPositive &&
            deadQuorum) {

            return DEAD;
        }

        /*
         * DEGRADED:
         *
         * несколько отрицательных признаков.
         * Один failed endpoint или один failed DNS
         * сеть в RED не переводят.
         */
        boolean degraded =
                webNegative >= 2 ||
                dnsNegative >= 2 ||
                (webNegative >= 1 &&
                 dnsNegative >= 1);

        if (degraded) {
            return DEGRADED;
        }

        if (hasPositive) {
            return OK;
        }

        return UNKNOWN;
    }

    static String stateName(int state) {
        switch (state) {
            case OK:
                return "OK";

            case DEGRADED:
                return "DEGRADED";

            case DEAD:
                return "DEAD";

            case UNKNOWN:
            default:
                return "UNKNOWN";
        }
    }
}
