package com.nethud.app;

/** Remaining text space from measured sheet dimensions, including system insets. */
final class SheetPagePlan {
    private SheetPagePlan() { }
    static int textBudget(int rootHeight, int topPadding, int bottomPadding,
            int handleHeight, int headingHeight, int actionsHeight, int messagePadding,
            int minimumLine, int headingReserve, int actionsReserve, int safety) {
        return Math.max(minimumLine, rootHeight - topPadding - bottomPadding - handleHeight
                - Math.max(headingHeight, headingReserve) - Math.max(actionsHeight, actionsReserve)
                - messagePadding - safety);
    }
}
