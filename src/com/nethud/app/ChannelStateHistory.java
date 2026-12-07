package com.nethud.app;

/*
 * Кольцевой буфер состояний канала.
 *
 * Цикл монитора: 500 мс (PollingIntervals.NET_MONITOR_MS).
 * 128 ячеек * 0.5 с ~= 64 с покрытия — окно ~60 секунд
 * с запасом. Потребители обязаны фильтровать по timeAt(),
 * а не по количеству элементов: каденция не гарантирована
 * (retry-пробуждения могут добавлять внеочередные записи).
 *
 * Память: 128 * (4 + 8) байт = 1536 байт.
 * Долгосрочного хранения нет.
 */
final class ChannelStateHistory {

    private static final int MAX_ITEMS = 128;

    private final int[] states = new int[MAX_ITEMS];
    private final long[] times = new long[MAX_ITEMS];

    private int cursor;
    private int count;

    void add(int state, long time) {
        states[cursor] = state;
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

    int stateAt(int index) {
        if (index < 0 || index >= count) {
            return ChannelStateClassifier.IDLE;
        }

        int pos = cursor - count + index;

        if (pos < 0) {
            pos += MAX_ITEMS;
        }

        return states[pos];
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
