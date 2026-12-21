package com.nethud.app;

import java.util.ArrayList;

/** Splits measured text lines into complete pages. */
final class TextPagePlan {
    private TextPagePlan() { }
    static int[][] pack(int[] tops, int[] bottoms, int available) {
        if (tops.length != bottoms.length || available <= 0) throw new IllegalArgumentException();
        ArrayList<int[]> pages = new ArrayList<>();
        int start = 0;
        for (int line = 0; line < tops.length; line++) {
            if (bottoms[line] - tops[line] > available) throw new IllegalArgumentException("Line exceeds page");
            if (line > start && bottoms[line] - tops[start] > available) {
                pages.add(new int[]{start, line});
                start = line;
            }
        }
        if (tops.length > 0) pages.add(new int[]{start, tops.length});
        return pages.toArray(new int[0][]);
    }
}
