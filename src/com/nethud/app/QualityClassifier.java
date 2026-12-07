package com.nethud.app;

/*
 * Итоговый вердикт качества канала (этап 2, S5).
 *
 * Сводит четыре независимых сигнала:
 *
 *   состояние канала     — ChannelStateStabilizer;
 *   RX/TX стабильность   — FlowStabilityMonitor
 *                          (просадка против рабочего уровня);
 *   DNS RTT, HTTPS TTFB  — уровни задержек последних проб;
 *   потери ответов       — RESPONSE_LOSS тех же проб.
 *
 * DNS/HTTPS не являются состоянием сети — только
 * признаками качества. Поэтому они не могут дать ERROR:
 * ERROR наступает исключительно из NO_INTERNET канала.
 *
 * Пороги задержек выведены из измеренной нормы устройства
 * (логи 1787214270324, 1787242434764): DNS 50–816 мс,
 * HTTPS TTFB 293–1849 мс. Порог — двукратный запас
 * над верхом нормы.
 *
 * static final int — совместимость со старым D8/R8.
 */
final class QualityClassifier {

    /*
     * Причина вердикта для строки состояния.
     * Приоритеты совпадают с classify().
     */
    static final int REASON_NONE = 0;
    static final int REASON_NO_NET = 1;
    static final int REASON_RATE_FREEZE = 2;
    static final int REASON_PROBES_LOST = 3;
    static final int REASON_RATE_UNSTABLE = 4;
    static final int REASON_PROBE_LOST = 5;
    static final int REASON_SLOW = 6;
    static final int REASON_NO_DATA = 7;

    static int explain(
            int channelState,
            boolean rateFreeze,
            boolean rateUnstable,
            long dnsRtt,
            long httpsTtfb,
            double dnsBaseline,
            double ttfbBaseline) {

        int verdict =
                classify(
                        channelState,
                        rateFreeze,
                        rateUnstable,
                        dnsRtt,
                        httpsTtfb,
                        dnsBaseline,
                        ttfbBaseline);

        boolean dnsFailed =
                dnsRtt == NetSnapshot.RESPONSE_LOSS;

        boolean httpsFailed =
                httpsTtfb == NetSnapshot.RESPONSE_LOSS;

        switch (verdict) {
            case ERROR:
                return REASON_NO_NET;

            case FREEZE:
                return REASON_RATE_FREEZE;

            case WARNING:
                if (rateUnstable) {
                    return REASON_RATE_UNSTABLE;
                }

                if (dnsFailed && httpsFailed) {
                    return REASON_PROBES_LOST;
                }

                if (dnsFailed || httpsFailed) {
                    return REASON_PROBE_LOST;
                }

                return REASON_SLOW;

            case UNKNOWN:
                return REASON_NO_DATA;

            default:
                return REASON_NONE;
        }
    }

    static final int OK = 0;
    static final int WARNING = 1;
    static final int FREEZE = 2;
    static final int ERROR = 3;
    static final int UNKNOWN = 4;

    /*
     * Деградация задержки: значение выше SLOW_RATIO
     * от нормы своего канала И выше абсолютного пола
     * (медленный, но стабильный канал — не деградация;
     * пол отсекает шум на быстрых каналах: 100 -> 260 мс
     * формально втрое хуже, фактически незаметно).
     * Пока норма не прогрета — щедрый абсолютный потолок.
     */
    static final double SLOW_RATIO = 2.5;

    static final long DNS_SLOW_FLOOR_MS = 1200L;
    static final long TTFB_SLOW_FLOOR_MS = 2500L;

    static final long DNS_COLD_CEIL_MS = 2500L;
    static final long TTFB_COLD_CEIL_MS = 6000L;

    private QualityClassifier() {
    }

    static int classify(
            int channelState,
            boolean rateFreeze,
            boolean rateUnstable,
            long dnsRtt,
            long httpsTtfb,
            double dnsBaseline,
            double ttfbBaseline) {

        if (channelState ==
                ChannelStateClassifier.NO_INTERNET) {
            return ERROR;
        }

        boolean dnsFailed =
                dnsRtt == NetSnapshot.RESPONSE_LOSS;

        boolean httpsFailed =
                httpsTtfb == NetSnapshot.RESPONSE_LOSS;

        // FREEZE requires a confirmed collapse of a previously active stream.
        // Endpoint failures alone are WARNING, independent of traffic demand.
        if (rateFreeze) {
            return FREEZE;
        }

        if (rateUnstable ||
                dnsFailed ||
                httpsFailed) {
            return WARNING;
        }

        if (isSlow(
                dnsRtt,
                dnsBaseline,
                DNS_SLOW_FLOOR_MS,
                DNS_COLD_CEIL_MS) ||
            isSlow(
                httpsTtfb,
                ttfbBaseline,
                TTFB_SLOW_FLOOR_MS,
                TTFB_COLD_CEIL_MS)) {
            return WARNING;
        }

        boolean noProbeData =
                dnsRtt == NetSnapshot.RESPONSE_UNKNOWN &&
                httpsTtfb == NetSnapshot.RESPONSE_UNKNOWN;

        /*
         * Нет ни одной пробы и канал молчит — судить не о чем.
         * При активном трафике отсутствие проб не мешает:
         * поток сам по себе свидетельство, а его просадку
         * ловит rate-механизм.
         */
        if (noProbeData &&
                channelState ==
                        ChannelStateClassifier.IDLE) {
            return UNKNOWN;
        }

        return OK;
    }

    /*
     * LOSS (-1) и UNKNOWN (-2) отрицательны — value >= 0
     * отсекает их до любых сравнений.
     */
    private static boolean isSlow(
            long value,
            double baseline,
            long floor,
            long coldCeil) {

        if (value < 0) {
            return false;
        }

        if (baseline < 0.0) {
            return value >= coldCeil;
        }

        return value >= floor &&
                value >= baseline * SLOW_RATIO;
    }
}
