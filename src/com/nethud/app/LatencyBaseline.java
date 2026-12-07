package com.nethud.app;

/*
 * Норма задержки конкретного канала.
 *
 * Абсолютные пороги между сетями не переживают:
 * измеренный TTFB-фон устройства в одной сессии
 * 293–1849 мс, в другой — медиана 3478 мс при живом
 * канале. Деградация — это отклонение от нормы
 * СВОЕГО канала, а не от константы.
 *
 * EMA (экспоненциальное скользящее среднее) с
 * асимметричной альфой: вниз быстро (канал стал
 * лучше — норма падает сразу), вверх медленно
 * (норма сопротивляется обучению на деградации,
 * иначе базлайн узаконит ухудшение).
 *
 * Обновление только на новых успешных пробах:
 * LOSS и UNKNOWN норму не трогают, удержанное
 * между пробами значение не учитывается повторно.
 */
final class LatencyBaseline {

    private static final double ALPHA_UP = 0.05;
    private static final double ALPHA_DOWN = 0.30;

    private double ema = -1.0;
    private long lastSeen = Long.MIN_VALUE;

    void observe(long value) {
        if (value < 0) {
            return;
        }

        if (value == lastSeen) {
            return;
        }

        lastSeen = value;

        if (ema < 0.0) {
            ema = value;
            return;
        }

        double alpha =
                value > ema
                        ? ALPHA_UP
                        : ALPHA_DOWN;

        ema += alpha * (value - ema);
    }

    /*
     * Отрицательное значение — норма не прогрета
     * (ни одной успешной пробы).
     */
    double value() {
        return ema;
    }

    void reset() {
        ema = -1.0;
        lastSeen = Long.MIN_VALUE;
    }
}
