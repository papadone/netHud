package com.nethud.app;

/** Direction lock shared by the settings panel and the update sheet. */
final class PanelGesture {
    enum Result { NONE, HORIZONTAL, VERTICAL }
    private final float slop;
    private final int verticalSign;
    private final boolean horizontal;
    private float startX, startY, dx, dy;
    private Result locked = Result.NONE;
    private boolean aborted;
    private int horizontalSign;

    PanelGesture(float slop, int verticalSign, boolean horizontal) {
        this.slop = Math.max(1f, slop);
        this.verticalSign = verticalSign;
        this.horizontal = horizontal;
    }

    void down(float x, float y) {
        startX = x; startY = y; dx = dy = 0f;
        locked = Result.NONE; aborted = false; horizontalSign = 0;
    }

    boolean move(float x, float y) {
        if (aborted) return true;
        dx = x - startX; dy = y - startY;
        if (locked == Result.HORIZONTAL &&
                (dx * horizontalSign < -slop || Math.abs(dy) > Math.abs(dx) * 1.5f && Math.abs(dy) > slop * 2f)) {
            cancel(); return true;
        }
        if (locked == Result.VERTICAL &&
                (dy * verticalSign < -slop || Math.abs(dx) > Math.abs(dy) * 1.5f && Math.abs(dx) > slop * 2f)) {
            cancel(); return true;
        }
        if (locked != Result.NONE) return true;
        float ax = Math.abs(dx), ay = Math.abs(dy);
        if (horizontal && ax > slop && ax > ay * 1.5f) {
            locked = Result.HORIZONTAL;
            horizontalSign = dx < 0 ? -1 : 1;
        }
        else if (dy * verticalSign > slop && ay > ax * 1.5f) locked = Result.VERTICAL;
        else if (Math.max(ax, ay) > slop * 2f) aborted = true;
        return claimed();
    }

    Result finish(float x, float y, float width) {
        move(x, y);
        Result result = Result.NONE;
        if (!aborted && locked == Result.HORIZONTAL &&
                Math.abs(dx) >= Math.max(slop * 2f, width / 3f)) result = Result.HORIZONTAL;
        if (!aborted && locked == Result.VERTICAL &&
                dy * verticalSign >= slop * 2f) result = Result.VERTICAL;
        cancel();
        return result;
    }

    void cancel() { aborted = true; locked = Result.NONE; dx = dy = 0f; }
    boolean claimed() { return locked != Result.NONE || aborted; }
    Result direction() { return locked; }
    float dx() { return dx; }
}
