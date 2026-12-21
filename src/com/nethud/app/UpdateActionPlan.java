package com.nethud.app;

/** Exactly one primary Release action is available for a given update state. */
final class UpdateActionPlan {
    enum Action { NONE, CHECK, DOWNLOAD, CANCEL, INSTALL }
    private UpdateActionPlan() { }
    static Action release(String state, boolean available, boolean idle) {
        if ("downloading".equals(state)) return Action.CANCEL;
        if (!idle || "permission".equals(state) || "installing".equals(state)
                || "awaiting_user".equals(state)) return Action.NONE;
        if ("ready".equals(state) || "install_failed".equals(state)) return Action.INSTALL;
        if (available && ("available".equals(state) || "cancelled".equals(state)
                || "error".equals(state))) return Action.DOWNLOAD;
        return Action.CHECK;
    }
}
