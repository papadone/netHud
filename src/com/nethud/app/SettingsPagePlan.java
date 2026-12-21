package com.nethud.app;

import java.util.ArrayList;

/** Packs measured setting rows without scrolling or discarding a row. */
final class SettingsPagePlan {
    private SettingsPagePlan() { }

    static int[][] pack(int[] heights, int available) {
        return pack(heights, new boolean[heights.length], available);
    }

    static int[][] pack(int[] heights, boolean[] headings, int available) {
        if (heights.length == 0) return new int[][] {{0, 0}};
        if (heights.length != headings.length) throw new IllegalArgumentException("heading count");
        int capacity = Math.max(1, available);
        ArrayList<int[]> pages = new ArrayList<>();
        int start = 0, used = 0;
        for (int i = 0; i < heights.length; i++) {
            int row = Math.max(1, heights[i]);
            if (used > 0 && used + row > capacity) {
                int end = i;
                // Keep a section caption with its first control whenever possible.
                if (headings[i - 1] && i - 1 > start
                        && Math.max(1, heights[i - 1]) <= capacity - row) end = i - 1;
                pages.add(new int[] {start, end});
                start = end;
                used = end == i ? 0 : Math.max(1, heights[i - 1]);
            }
            used += row;
        }
        pages.add(new int[] {start, heights.length});
        return pages.toArray(new int[0][]);
    }
}
