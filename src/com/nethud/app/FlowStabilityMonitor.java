package com.nethud.app;

/*
 * Стабильность активного потока (новая цепочка S5).
 *
 * Один компонент вместо связки NetworkModeClassifier +
 * NetworkQualityClassifier + внешних рабочих уровней:
 *
 *   валидация сырого TrafficStats-семпла (монотонность
 *   счётчиков, разрывы времени, прогрев);
 *   маска собственных проб NetHUD (слабый трафик внутри
 *   probe-окна не наблюдается);
 *   свидетельство активности для reachability и каденции
 *   проб;
 *   рабочие уровни направлений (NetworkRateBaseline);
 *   машина NORMAL / UNSTABLE / FREEZE с метками
 *   фактического начала переходов для backfill.
 *
 * Контекст направления берётся из СТАБИЛИЗИРОВАННОГО
 * состояния канала новой цепочки, а не из собственного
 * определения режима: одна истина. Константы каналов
 * совпадают числом (IDLE 0, DOWNLOAD 1, UPLOAD 2,
 * BIDIRECTIONAL 3), NO_INTERNET трактуется как IDLE.
 *
 * Пороги и подтверждения перенесены дословно из
 * подтверждённой на устройстве rate-машины и защищены
 * регрессионным набором (test/RegressionSuite.java).
 */
final class FlowStabilityMonitor {

    static final int NORMAL = 0;
    static final int UNSTABLE = 1;
    static final int FREEZE = 2;

    static final int SAMPLE_NONE = 0;
    static final int SAMPLE_WARMUP = 1;
    static final int SAMPLE_VALID = 2;
    static final int SAMPLE_UNSUPPORTED = 3;
    static final int SAMPLE_COUNTER_RESET = 4;
    static final int SAMPLE_GAP = 5;

    private static final long MIN_SAMPLE_MS = 250L;
    private static final long MAX_SAMPLE_GAP_MS = 2_000L;

    /*
     * Активность для reachability и каденции проб —
     * тот же порог, что у активности направления
     * новой цепочки.
     */
    private static final double ACTIVITY_BPS = 10_000.0;
    private static final long RECENT_ACTIVITY_TIMEOUT_MS =
            30_000L;

    /*
     * Слабый трафик внутри собственного probe-окна
     * не наблюдается. Сильный уже нельзя списать
     * только на пробы NetHUD.
     */
    private static final double MASKED_STRONG_BPS = 65_536.0;

    /*
     * Семантика владельца (28.08.2026): просадка —
     * падение на 50–75% от рабочей (ratio 0.25–0.50),
     * фриз — на 75% и глубже (ratio <= 0.25).
     * Гистерезисы выхода сохранены по духу старых.
     */
    /*
     * Шкала владельца (28.08.2026) на МГНОВЕННОЙ
     * скорости: просадка — падение 50–75%, фриз —
     * >= 75%. Машина ест 6-секундно сглаженный ряд,
     * поэтому пороги — трансляция шкалы через окно:
     * событие "фриз" даёт сглаженное дно ~0.35–0.40,
     * "просадка" — 0.45–0.60. На событиях длиннее
     * окна пороги совпадают со шкалой точно; на
     * коротких границы плывут физикой окна.
     */
    private static final double WARNING_ENTER_RATIO = 0.60;
    private static final double FREEZE_ENTER_RATIO = 0.40;
    private static final double WARNING_EXIT_RATIO = 0.75;
    private static final double FREEZE_EXIT_RATIO = 0.55;

    private static final long WARNING_CONFIRM_MS = 1_500L;
    private static final long FREEZE_CONFIRM_MS = 2_000L;
    private static final long RECOVERY_CONFIRM_MS = 2_500L;

    /* ---- валидация семпла ---- */

    private boolean haveCounters;
    private long previousTime;
    private long previousRx;
    private long previousTx;

    private boolean sampleAccepted;
    private int sampleStatus = SAMPLE_NONE;
    private boolean ownProbeAmbiguous;

    private long lastActivityAt;
    private long lastValidSampleAt = -1L;

    /* ---- рабочие уровни ---- */

    private final NetworkRateBaseline workingRxBaseline =
            new NetworkRateBaseline();

    private final NetworkRateBaseline workingTxBaseline =
            new NetworkRateBaseline();

    /* ---- машина состояния ---- */

    private int state = NORMAL;
    private boolean stateChanged;
    private boolean currentRateEvidence;

    private int candidateState = NORMAL;
    private long candidateSince;
    private long recoverySince;

    private long lastTransitionSince;

    void reset() {
        haveCounters = false;
        previousTime = 0L;
        previousRx = 0L;
        previousTx = 0L;

        sampleAccepted = false;
        sampleStatus = SAMPLE_NONE;
        ownProbeAmbiguous = false;
        lastActivityAt = 0L;
        lastValidSampleAt = -1L;

        workingRxBaseline.reset();
        workingTxBaseline.reset();

        state = NORMAL;
        stateChanged = false;
        currentRateEvidence = false;
        candidateState = NORMAL;
        candidateSince = 0L;
        recoverySince = 0L;
        lastTransitionSince = 0L;
    }

    /* ==================== семпл ==================== */

    /*
     * Возвращает true, если семпл учтён (в том числе
     * как невалидный со статусом); false — слишком
     * частый вызов, игнор.
     */
    boolean updateSample(
            long now,
            long rxBytes,
            long txBytes,
            boolean ownProbeMask) {

        sampleAccepted = false;
        sampleStatus = SAMPLE_NONE;
        ownProbeAmbiguous = false;

        if (rxBytes < 0L ||
            txBytes < 0L) {

            haveCounters = false;
            sampleAccepted = true;
            sampleStatus = SAMPLE_UNSUPPORTED;
            invalidateRate(true);
            return true;
        }

        if (!haveCounters) {
            setCounters(now, rxBytes, txBytes);
            sampleAccepted = true;
            sampleStatus = SAMPLE_WARMUP;
            return true;
        }

        long dt = now - previousTime;

        if (dt < MIN_SAMPLE_MS) {
            return false;
        }

        if (dt > MAX_SAMPLE_GAP_MS) {
            setCounters(now, rxBytes, txBytes);
            sampleAccepted = true;
            sampleStatus = SAMPLE_GAP;
            invalidateRate(true);
            return true;
        }

        if (rxBytes < previousRx ||
            txBytes < previousTx) {

            setCounters(now, rxBytes, txBytes);
            sampleAccepted = true;
            sampleStatus = SAMPLE_COUNTER_RESET;
            invalidateRate(true);
            return true;
        }

        double rxBps =
                (rxBytes - previousRx) * 1000.0 / dt;

        double txBps =
                (txBytes - previousTx) * 1000.0 / dt;

        setCounters(now, rxBytes, txBytes);

        sampleAccepted = true;
        sampleStatus = SAMPLE_VALID;

        double peak = Math.max(rxBps, txBps);

        if (ownProbeMask &&
            rxBps + txBps > 0.0 &&
            peak < MASKED_STRONG_BPS) {

            ownProbeAmbiguous = true;
            invalidateRate(false);
            return true;
        }

        lastValidSampleAt = now;

        if (rxBps + txBps >= ACTIVITY_BPS) {
            lastActivityAt = now;
        }

        return true;
    }

    /* Missing measurements are not a measured recovery. Start confirmation anew;
     * do not backfill NORMAL across the last real collapse. No new timeout. */
    private void invalidateRate(boolean resetWorking) {
        state = NORMAL;
        stateChanged = false;
        currentRateEvidence = false;
        lastValidSampleAt = -1L;
        clearCandidate();
        recoverySince = 0L;
        lastTransitionSince = 0L;
        if (resetWorking) {
            workingRxBaseline.reset();
            workingTxBaseline.reset();
        }
    }

    boolean hasFreshSample(long now) {
        return lastValidSampleAt >= 0L && now >= lastValidSampleAt &&
                now - lastValidSampleAt <= MAX_SAMPLE_GAP_MS;
    }

    private void setCounters(
            long now,
            long rxBytes,
            long txBytes) {

        haveCounters = true;
        previousTime = now;
        previousRx = rxBytes;
        previousTx = txBytes;
    }

    boolean isSampleAccepted() {
        return sampleAccepted;
    }

    int getSampleStatus() {
        return sampleStatus;
    }

    boolean isOwnProbeAmbiguous() {
        return ownProbeAmbiguous;
    }

    boolean isTrafficActive(long now) {
        return lastActivityAt > 0L &&
                now - lastActivityAt <
                        RECENT_ACTIVITY_TIMEOUT_MS;
    }

    /* ==================== наблюдение ==================== */

    /*
     * Вызывается после стабилизатора канала на каждом
     * такте с ВАЛИДНЫМ и однозначным семплом.
     *
     * channelState        — стабилизированное состояние;
     * channelPending      — у стабилизатора есть кандидат,
     *                       отличный от подтверждённого:
     *                       семпл может принадлежать новому
     *                       направлению и не должен ни
     *                       загрязнять уровни старого, ни
     *                       считаться его просадкой;
     * channelJustChanged  — подтверждённый переход этим
     *                       тактом: уровни сбрасываются,
     *                       норма нового направления
     *                       строится заново.
     */
    void observe(
            long now,
            int channelState,
            boolean channelPending,
            boolean channelJustChanged,
            double rxQualityRate,
            double txQualityRate,
            boolean internetOff) {

        stateChanged = false;

        if (!sampleAccepted ||
            sampleStatus != SAMPLE_VALID ||
            ownProbeAmbiguous) {

            return;
        }

        if (channelJustChanged) {
            workingRxBaseline.reset();
            workingTxBaseline.reset();
        }

        int mode = rateMode(channelState);

        if (!channelPending &&
            !channelJustChanged &&
            mode != ChannelStateClassifier.IDLE) {

            boolean stableBlue =
                    state == NORMAL &&
                    !internetOff;

            if (mode ==
                    ChannelStateClassifier.DOWNLOAD) {

                workingRxBaseline.observe(
                        now, rxQualityRate, stableBlue);

            } else if (mode ==
                    ChannelStateClassifier.UPLOAD) {

                workingTxBaseline.observe(
                        now, txQualityRate, stableBlue);

            } else {
                workingRxBaseline.observe(
                        now, rxQualityRate, stableBlue);

                workingTxBaseline.observe(
                        now, txQualityRate, stableBlue);
            }
        }

        int observedMode =
                channelPending || channelJustChanged
                        ? ChannelStateClassifier.IDLE
                        : mode;

        observeRate(
                now,
                observedMode,
                rxQualityRate,
                txQualityRate);
    }

    private static int rateMode(int channelState) {
        return channelState ==
                ChannelStateClassifier.NO_INTERNET
                ? ChannelStateClassifier.IDLE
                : channelState;
    }

    /* -------- машина состояния (перенос дословный) -------- */

    private void observeRate(
            long now,
            int mode,
            double rxRate,
            double txRate) {


        double ratio =
                activeRateRatio(
                        mode,
                        rxRate,
                        txRate);

        if (!Double.isFinite(ratio)) {
            clearCandidate();
            recoverySince = 0L;
            transitionTo(NORMAL);
            currentRateEvidence = false;
            return;
        }

        int instantState = instantSeverity(ratio);

        if (state == NORMAL) {
            observeNormal(now, instantState);
        } else if (state == UNSTABLE) {
            observeUnstable(now, ratio, instantState);
        } else {
            observeFreeze(now, ratio);
        }

        currentRateEvidence = state != NORMAL;
    }

    private void observeNormal(
            long now,
            int instantState) {

        recoverySince = 0L;

        if (instantState == NORMAL) {
            clearCandidate();
            return;
        }

        if (candidateState != instantState) {
            candidateState = instantState;
            candidateSince = now;
            return;
        }

        long required =
                instantState == FREEZE
                        ? FREEZE_CONFIRM_MS
                        : WARNING_CONFIRM_MS;

        if (elapsed(now, candidateSince, required)) {
            lastTransitionSince = candidateSince;
            transitionTo(instantState);
            clearCandidate();
        }
    }

    private void observeUnstable(
            long now,
            double ratio,
            int instantState) {

        if (instantState == FREEZE) {
            recoverySince = 0L;

            if (candidateState != FREEZE) {
                candidateState = FREEZE;
                candidateSince = now;
                return;
            }

            if (elapsed(
                    now,
                    candidateSince,
                    FREEZE_CONFIRM_MS)) {

                lastTransitionSince = candidateSince;
                transitionTo(FREEZE);
                clearCandidate();
            }

            return;
        }

        clearCandidate();

        if (ratio >= WARNING_EXIT_RATIO) {
            if (recoverySince == 0L) {
                recoverySince = now;
                return;
            }

            if (elapsed(
                    now,
                    recoverySince,
                    RECOVERY_CONFIRM_MS)) {

                lastTransitionSince = recoverySince;
                transitionTo(NORMAL);
                recoverySince = 0L;
            }

        } else {
            recoverySince = 0L;
        }
    }

    private void observeFreeze(
            long now,
            double ratio) {

        clearCandidate();

        if (ratio < FREEZE_EXIT_RATIO) {
            recoverySince = 0L;
            return;
        }

        if (recoverySince == 0L) {
            recoverySince = now;
            return;
        }

        if (!elapsed(
                now,
                recoverySince,
                RECOVERY_CONFIRM_MS)) {

            return;
        }

        lastTransitionSince = recoverySince;

        transitionTo(
                ratio >= WARNING_EXIT_RATIO
                        ? NORMAL
                        : UNSTABLE);

        recoverySince = 0L;
    }

    private double activeRateRatio(
            int mode,
            double rxRate,
            double txRate) {

        if (mode ==
                ChannelStateClassifier.DOWNLOAD) {

            return oneRateRatio(
                    rxRate,
                    workingRxBaseline);
        }

        if (mode ==
                ChannelStateClassifier.UPLOAD) {

            return oneRateRatio(
                    txRate,
                    workingTxBaseline);
        }

        if (mode ==
                ChannelStateClassifier.BIDIRECTIONAL) {

            double rxRatio =
                    oneRateRatio(
                            rxRate,
                            workingRxBaseline);

            double txRatio =
                    oneRateRatio(
                            txRate,
                            workingTxBaseline);

            if (Double.isFinite(rxRatio) &&
                Double.isFinite(txRatio)) {

                return Math.min(rxRatio, txRatio);
            }

            if (Double.isFinite(rxRatio)) {
                return rxRatio;
            }

            return txRatio;
        }

        return Double.NaN;
    }

    private static double oneRateRatio(
            double currentRate,
            NetworkRateBaseline baseline) {

        double working =
                baseline.getWorkingRate();

        if (!baseline.isReady() ||
            !Double.isFinite(currentRate) ||
            !Double.isFinite(working) ||
            working <= 0.0) {

            return Double.NaN;
        }

        return Math.max(
                0.0,
                currentRate / working);
    }

    private static int instantSeverity(double ratio) {
        if (ratio <= FREEZE_ENTER_RATIO) {
            return FREEZE;
        }

        if (ratio <= WARNING_ENTER_RATIO) {
            return UNSTABLE;
        }

        return NORMAL;
    }

    private void transitionTo(int nextState) {
        if (state == nextState) {
            return;
        }

        state = nextState;
        stateChanged = true;
    }

    private void clearCandidate() {
        candidateState = NORMAL;
        candidateSince = 0L;
    }

    private static boolean elapsed(
            long now,
            long since,
            long duration) {

        return since > 0L &&
                now >= since &&
                now - since >= duration;
    }

    /* ==================== чтение ==================== */

    int getState() {
        return state;
    }

    boolean hasStateChanged() {
        return stateChanged;
    }

    long lastTransitionSince() {
        return lastTransitionSince;
    }

    boolean hasCurrentRateEvidence() {
        return currentRateEvidence;
    }

    boolean workingReadyFor(int channelState) {
        int mode = rateMode(channelState);

        if (mode ==
                ChannelStateClassifier.DOWNLOAD) {
            return workingRxBaseline.isReady();
        }

        if (mode ==
                ChannelStateClassifier.UPLOAD) {
            return workingTxBaseline.isReady();
        }

        if (mode ==
                ChannelStateClassifier.BIDIRECTIONAL) {
            return workingRxBaseline.isReady() &&
                    workingTxBaseline.isReady();
        }

        return false;
    }
}
