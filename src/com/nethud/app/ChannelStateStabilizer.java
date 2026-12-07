package com.nethud.app;

/*
 * Подавление дребезга состояния канала.
 *
 * Измеренный факт (лог 1787214270324): сырой классификатор
 * даёт 8.6 переходов/мин, 54% пребываний короче 3 с —
 * дребезг на пороге активности и на границе ratio.
 *
 * Механизм: кандидат-состояние фиксируется только после
 * CONFIRM_SAMPLES подряд одинаковых сырых состояний.
 * 6 тактов * 500 мс (NET_MONITOR_MS) = 3.0 с подтверждения.
 * Симуляция на данных устройства: 8.6 -> 1.9 переходов/мин,
 * доли фаз сохраняются.
 *
 * Исключение: транспортный NO_INTERNET (internetOff)
 * фиксируется мгновенно — это жёсткий факт системы,
 * а не шумное измерение. Выход из него подтверждается
 * как обычно (3.0 с) — гасит мерцание восстановления.
 *
 * Один механизм закрывает обе шумные границы и любые
 * будущие: уровень фильтруется по времени, а не по
 * амплитуде.
 */
final class ChannelStateStabilizer {

    private static final int CONFIRM_SAMPLES = 6;

    private static final int NONE = -1;

    private int committed = NONE;
    private int candidate = NONE;
    private int candidateCount;

    private boolean lastCommitChanged;

    int stabilize(int raw, boolean internetOff) {
        lastCommitChanged = false;

        if (internetOff) {
            lastCommitChanged =
                    committed !=
                    ChannelStateClassifier.NO_INTERNET;

            committed =
                    ChannelStateClassifier.NO_INTERNET;
            candidate = NONE;
            candidateCount = 0;
            return committed;
        }

        if (committed == NONE) {
            committed = raw;
            lastCommitChanged = true;
            return committed;
        }

        if (raw == committed) {
            candidate = NONE;
            candidateCount = 0;
            return committed;
        }

        if (raw == candidate) {
            candidateCount++;
        } else {
            candidate = raw;
            candidateCount = 1;
        }

        if (candidateCount >= CONFIRM_SAMPLES) {
            committed = raw;
            candidate = NONE;
            candidateCount = 0;
            lastCommitChanged = true;
        }

        return committed;
    }

    /*
     * Для FlowStabilityMonitor: кандидат стабилизатора
     * (NONE, если совпадает с подтверждённым) и факт
     * подтверждённого перехода последним тактом.
     */
    int candidateState() {
        return candidate;
    }

    int committedState() {
        return committed;
    }

    boolean lastCommitChanged() {
        return lastCommitChanged;
    }
}
