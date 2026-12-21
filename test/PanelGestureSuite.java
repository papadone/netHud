package com.nethud.app;

/** Models ViewGroup interception: the first intercepted MOVE cancels its child. */
public final class PanelGestureSuite {
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("case " + checks);
    }

    private static final class Route {
        final PanelGesture gesture;
        final float width;
        boolean child, cancelled, click, claimed;
        int cancels;

        Route(int vertical, boolean horizontal, float width, boolean child) {
            gesture = new PanelGesture(12, vertical, horizontal);
            this.width = width;
            this.child = child;
            gesture.down(100, 100);
        }

        void move(float rawX, float rawY) {
            boolean intercept = gesture.move(rawX, rawY);
            if (intercept && child && !claimed) { cancelled = true; cancels++; }
            claimed |= intercept;
            // Android sends the first intercepted MOVE as CANCEL to the child;
            // PanelGesture has already recorded it before onTouchEvent starts.
        }

        PanelGesture.Result up(float rawX, float rawY) {
            if (child && !claimed) click = true;
            return gesture.finish(rawX, rawY, width);
        }

        void pointer() {
            if (child && !claimed) { cancelled = true; cancels++; }
            claimed = true;
            gesture.cancel();
        }
    }

    public static void main(String[] args) {
        for (boolean child : new boolean[]{false, true}) {
            for (float end : new float[]{-20, 220}) {
                Route settings = new Route(-1, true, 300, child);
                settings.move(end, 105);
                check(settings.up(end, 105) == PanelGesture.Result.HORIZONTAL);
                check(!settings.click && (!child || settings.cancels == 1));
            }
            Route upward = new Route(-1, true, 300, child);
            upward.move(104, 35);
            check(upward.up(104, 35) == PanelGesture.Result.VERTICAL);
            check(!upward.click);

            Route sheet = new Route(1, false, 300, child);
            sheet.move(105, 165);
            check(sheet.up(105, 165) == PanelGesture.Result.VERTICAL);
            check(!sheet.click);

            Route shortMove = new Route(-1, true, 300, child);
            shortMove.move(108, 104);
            check(shortMove.up(108, 104) == PanelGesture.Result.NONE);
            check(shortMove.click == child);

            Route diagonal = new Route(-1, true, 300, child);
            diagonal.move(135, 135);
            check(diagonal.up(135, 135) == PanelGesture.Result.NONE);
            check(!diagonal.click && (!child || diagonal.cancelled));

            Route wrongVertical = new Route(-1, true, 300, child);
            wrongVertical.move(103, 140);
            check(wrongVertical.up(103, 140) == PanelGesture.Result.NONE);
            check(!wrongVertical.click);

            Route secondFinger = new Route(-1, true, 300, child);
            secondFinger.pointer();
            check(secondFinger.up(220, 100) == PanelGesture.Result.NONE);
            check(!secondFinger.click);

            Route reverse = new Route(-1, true, 300, child);
            reverse.move(65, 100);
            reverse.move(125, 100);
            check(reverse.up(125, 100) == PanelGesture.Result.NONE);
            check(!reverse.click && (!child || reverse.cancels == 1));

            Route cancelled = new Route(-1, true, 300, child);
            cancelled.move(40, 100);
            cancelled.gesture.cancel();
            check(cancelled.up(0, 100) == PanelGesture.Result.NONE);

            Route sheetDiagonal = new Route(1, false, 300, child);
            sheetDiagonal.move(135, 135);
            check(sheetDiagonal.up(135, 135) == PanelGesture.Result.NONE);
            check(!sheetDiagonal.click);
        }
        Route repeat = new Route(-1, true, 300, true);
        repeat.move(0, 100);
        check(repeat.up(0, 100) == PanelGesture.Result.HORIZONTAL);
        repeat.gesture.down(100, 100);
        check(repeat.gesture.finish(100, 100, 300) == PanelGesture.Result.NONE);
        System.out.println("Panel gesture routing: " + checks + " PASS");
    }
}
