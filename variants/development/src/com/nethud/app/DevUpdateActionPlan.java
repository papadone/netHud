package com.nethud.app;

/** Local DEV rehearsal actions; this class is absent from Release. */
final class DevUpdateActionPlan {
    enum Action { CHECK, DOWNLOAD, CANCEL, FINISH }
    private DevUpdateActionPlan() { }
    static Action choose(String state) {
        if ("downloading".equals(state)) return Action.CANCEL;
        if ("ready".equals(state)) return Action.FINISH;
        if ("available".equals(state) || "cancelled".equals(state)) return Action.DOWNLOAD;
        return Action.CHECK;
    }
}
