package com.nethud.app;

/**
 * S5 STAB-5.1: рабочая скорость текущего активного потока.
 *
 * Память фиксирована.
 * Историю с момента запуска класс не накапливает.
 */
final class NetworkRateBaseline {

    private static final int BOOTSTRAP_CAPACITY = 12;
    private static final int BOOTSTRAP_REQUIRED = 7;
    private static final long BOOTSTRAP_MIN_WINDOW_MS = 3_000L;

    /*
     * цепочки канала принимает sample не чаще 250 мс.
     * 128 элементов покрывают минимум 32 секунды даже при
     * максимально частом допустимом sampling.
     */
    private static final int GOOD_CAPACITY = 128;

    private static final long GOOD_WINDOW_MS = 30_000L;
    private static final long MIN_GOOD_WINDOW_MS = 20_000L;

    private static final double RAMP_UP_FACTOR = 0.10;
    private static final double NARROW_RANGE_FACTOR = 0.15;
    private static final double BELOW_WORKING_FACTOR = 0.85;

    private final long[] bootstrapTimes =
            new long[BOOTSTRAP_CAPACITY];

    private final double[] bootstrap =
            new double[BOOTSTRAP_CAPACITY];

    private int bootstrapCount;

    private final long[] goodTimes =
            new long[GOOD_CAPACITY];

    private final double[] goodRates =
            new double[GOOD_CAPACITY];

    private int goodHead;
    private int goodCount;

    private double workingRate =
            Double.NaN;

    void reset() {
        bootstrapCount = 0;

        goodHead = 0;
        goodCount = 0;

        workingRate = Double.NaN;
    }

    void observe(
            long now,
            double currentRate,
            boolean stableBlue) {

        if (!Double.isFinite(currentRate) ||
            currentRate < 0.0) {

            return;
        }

        if (!isReady()) {
            addBootstrap(
                    now,
                    currentRate);

            if (bootstrapReady()) {
                workingRate =
                        bootstrapMedian();
            }

            return;
        }

        /*
         * Устойчивый рост принимаем постепенно.
         * Проблемный/неподтверждённый интервал
         * baseline не должен двигать вообще.
         */
        if (!stableBlue) {
            return;
        }

        /*
         * Небольшой устойчивый рост можно принимать постепенно.
         * Большой скачок считаем возможным burst и сначала
         * требуем устойчивого уровня во времени.
         */
        if (currentRate > workingRate &&
            currentRate <=
                    workingRate *
                    (1.0 + NARROW_RANGE_FACTOR)) {

            workingRate =
                    workingRate *
                    (1.0 - RAMP_UP_FACTOR) +
                    currentRate *
                    RAMP_UP_FACTOR;
        }

        addGoodRate(
                now,
                currentRate);

        trimGoodWindow(now);

        double stableLevel =
                stableStepLevel();

        if (Double.isFinite(stableLevel)) {
            boolean lowerLevel =
                    stableLevel <
                    workingRate *
                    BELOW_WORKING_FACTOR;

            boolean higherLevel =
                    stableLevel >
                    workingRate *
                    (1.0 + NARROW_RANGE_FACTOR);

            if (lowerLevel || higherLevel) {
                workingRate = stableLevel;
                clearGood();
            }
        }
    }

    private void addBootstrap(
            long now,
            double rate) {

        if (bootstrapCount <
                BOOTSTRAP_CAPACITY) {

            bootstrapTimes[bootstrapCount] = now;
            bootstrap[bootstrapCount] = rate;
            bootstrapCount++;
            return;
        }

        for (int i = 1;
             i < BOOTSTRAP_CAPACITY;
             i++) {

            bootstrapTimes[i - 1] =
                    bootstrapTimes[i];

            bootstrap[i - 1] =
                    bootstrap[i];
        }

        bootstrapTimes[
                BOOTSTRAP_CAPACITY - 1] =
                now;

        bootstrap[
                BOOTSTRAP_CAPACITY - 1] =
                rate;
    }

    private boolean bootstrapReady() {
        if (bootstrapCount <
                BOOTSTRAP_REQUIRED) {

            return false;
        }

        long duration =
                bootstrapTimes[
                        bootstrapCount - 1] -
                bootstrapTimes[0];

        return duration >=
                BOOTSTRAP_MIN_WINDOW_MS;
    }

    /*
     * Bootstrap должен переживать одиночный ранний burst.
     * Median нескольких секунд samples задаёт центральный уровень,
     * а не превращает единичный максимум в workingRate.
     */
    private double bootstrapMedian() {
        double[] sorted =
                new double[bootstrapCount];

        for (int i = 0;
             i < bootstrapCount;
             i++) {

            sorted[i] = bootstrap[i];
        }

        for (int i = 1;
             i < sorted.length;
             i++) {

            double value = sorted[i];
            int j = i - 1;

            while (j >= 0 &&
                   sorted[j] > value) {

                sorted[j + 1] = sorted[j];
                j--;
            }

            sorted[j + 1] = value;
        }

        int middle =
                sorted.length / 2;

        if ((sorted.length & 1) != 0) {
            return sorted[middle];
        }

        return (
                sorted[middle - 1] +
                sorted[middle]
        ) / 2.0;
    }

    private void addGoodRate(
            long now,
            double rate) {

        int index =
                (goodHead + goodCount)
                % GOOD_CAPACITY;

        if (goodCount ==
                GOOD_CAPACITY) {

            goodHead =
                    (goodHead + 1)
                    % GOOD_CAPACITY;

            index =
                    (goodHead +
                     goodCount - 1)
                    % GOOD_CAPACITY;

        } else {
            goodCount++;
        }

        goodTimes[index] = now;
        goodRates[index] = rate;
    }

    private void trimGoodWindow(
            long now) {

        while (goodCount > 0) {
            long oldest =
                    goodTimes[goodHead];

            long age =
                    now - oldest;

            if (age >= 0L &&
                age <= GOOD_WINDOW_MS) {

                break;
            }

            goodHead =
                    (goodHead + 1)
                    % GOOD_CAPACITY;

            goodCount--;
        }
    }

    private double stableStepLevel() {
        if (goodCount < 2 ||
            !isReady()) {

            return Double.NaN;
        }

        int newestIndex =
                (goodHead +
                 goodCount - 1)
                % GOOD_CAPACITY;

        long duration =
                goodTimes[newestIndex] -
                goodTimes[goodHead];

        if (duration <
                MIN_GOOD_WINDOW_MS) {

            return Double.NaN;
        }

        double min =
                Double.POSITIVE_INFINITY;

        double max =
                Double.NEGATIVE_INFINITY;

        double sum = 0.0;

        for (int i = 0;
             i < goodCount;
             i++) {

            int index =
                    (goodHead + i)
                    % GOOD_CAPACITY;

            double rate =
                    goodRates[index];

            min = Math.min(
                    min,
                    rate);

            max = Math.max(
                    max,
                    rate);

            sum += rate;
        }

        double average =
                sum / goodCount;

        boolean narrowRange =
                max - min <
                workingRate *
                NARROW_RANGE_FACTOR;

        return narrowRange
                ? average
                : Double.NaN;
    }

    private void clearGood() {
        goodHead = 0;
        goodCount = 0;
    }

    void clearGoodSamples() {
        clearGood();
    }

    boolean isReady() {
        return Double.isFinite(
                workingRate);
    }

    double getWorkingRate() {
        return workingRate;
    }
}
