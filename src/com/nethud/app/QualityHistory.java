package com.nethud.app;

/*
 * Кольцевой буфер вердиктов качества.
 *
 * Зеркало ChannelStateHistory: 128 ячеек * ~0.5 с = ~64 с,
 * потребители фильтруют по timeAt(). Отдельный класс,
 * а не общий, из-за семантики умолчания: вне диапазона
 * качество UNKNOWN, а не OK.
 *
 * Память: 1536 байт. Долгосрочного хранения нет.
 */
final class QualityHistory {

    private static final int MAX_ITEMS = 128;

    private final int[] verdicts = new int[MAX_ITEMS];
    private final long[] times = new long[MAX_ITEMS];

    private int cursor;
    private int count;

    void add(int verdict, long time) {
        verdicts[cursor] = verdict;
        times[cursor] = time;

        cursor++;

        if (cursor >= MAX_ITEMS) {
            cursor = 0;
        }

        if (count < MAX_ITEMS) {
            count++;
        }
    }

    int size() {
        return count;
    }

    int verdictAt(int index) {
        if (index < 0 || index >= count) {
            return QualityClassifier.UNKNOWN;
        }

        int pos = cursor - count + index;

        if (pos < 0) {
            pos += MAX_ITEMS;
        }

        return verdicts[pos];
    }

    long timeAt(int index) {
        if (index < 0 || index >= count) {
            return 0;
        }

        int pos = cursor - count + index;

        if (pos < 0) {
            pos += MAX_ITEMS;
        }

        return times[pos];
    }
}
