package com.nethud.app;

/*
 * Классификация состояния канала по сырым данным.
 *
 * Модель:
 *
 *   направление активно, если его скорость >= MIN_TRAFFIC_BPS;
 *   при двух активных направлениях доминирование решает
 *   отношение DIRECTION_RATIO.
 *
 * NO_INTERNET определяется подтверждённым internetOff от NetMonitor:
 * отсутствие транспорта / reachability DEAD / handoff. Отказы двух
 * отдельных проб не заменяют quorum доступности интернета.
 *
 * static final int вместо enum:
 * совместимость со старым D8/R8 в Termux.
 */
public final class ChannelStateClassifier {

    public static final int IDLE = 0;
    public static final int DOWNLOAD = 1;
    public static final int UPLOAD = 2;
    public static final int BIDIRECTIONAL = 3;
    public static final int NO_INTERNET = 4;

    private static final double MIN_TRAFFIC_BPS = 10000.0;
    private static final double DIRECTION_RATIO = 3.0;

    private ChannelStateClassifier() {
    }

    public static int classify(
            double rxBps,
            double txBps,
            boolean internetOff,
            boolean dnsFailed,
            boolean httpsFailed) {

        boolean rxActive =
                rxBps >= MIN_TRAFFIC_BPS;

        boolean txActive =
                txBps >= MIN_TRAFFIC_BPS;

        // Internet unavailability is confirmed by the caller's transport /
        // reachability quorum. Two last probe values alone cannot confirm it.
        if (internetOff) {
            return NO_INTERNET;
        }

        if (!rxActive &&
                !txActive) {
            return IDLE;
        }

        if (rxActive &&
                txActive) {

            double dominant =
                    Math.max(rxBps, txBps);

            double minor =
                    Math.min(rxBps, txBps);

            /*
             * Умножение вместо деления:
             * minor >= MIN_TRAFFIC_BPS > 0,
             * защитный Math.max(1.0, ...) не нужен.
             */
            if (dominant <
                    minor * DIRECTION_RATIO) {
                return BIDIRECTIONAL;
            }

            return rxBps >= txBps
                    ? DOWNLOAD
                    : UPLOAD;
        }

        return rxActive
                ? DOWNLOAD
                : UPLOAD;
    }
}
