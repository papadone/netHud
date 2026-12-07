package com.nethud.app;

final class SimulationController {

    private static volatile boolean enabled;
    private static volatile boolean running;
    private static volatile int scenarioIndex;
    private static volatile long revision;

    /*
     * SIM-3: инъекции событий на лету поверх любого
     * идущего сценария. SIM-5 (стресс) использует те
     * же типы автоматически.
     */
    static final int INJECT_NONE = 0;
    static final int INJECT_DROP = 1;
    static final int INJECT_SPIKE = 2;
    static final int INJECT_FREEZE = 3;
    static final int INJECT_LOSS = 4;
    static final int INJECT_DIP = 5;

    private static volatile int injectType;
    private static volatile long injectUntil;
    private static volatile int appliedInject;


    private SimulationController() {
    }

    static boolean isEnabled() {
        return enabled;
    }

    static boolean isRunning() {
        return enabled && running;
    }

    static int scenarioIndex() {
        return scenarioIndex;
    }

    static long revision() {
        return revision;
    }

    static int baseCount() {
        return SimulationScenario.count();
    }

    static boolean isStress(int index) {
        return index == baseCount();
    }

    static int stressBaseIndex() {
        // REAL_HOME_WIFI — база стресс-комбо.
        return 1;
    }

    static String scenarioId() {
        if (isStress(scenarioIndex)) {
            return "STRESS_COMBO";
        }

        return SimulationScenario.id(
                scenarioIndex);
    }

    static String[] scenarioNames() {
        String[] base =
                SimulationScenario.names();

        String[] all =
                new String[base.length + 1];

        System.arraycopy(
                base, 0, all, 0, base.length);

        all[base.length] = "STRESS_COMBO";

        return all;
    }

    static void inject(
            int type,
            long now,
            long durationMs) {

        if (!isRunning() ||
            type == INJECT_NONE) {

            return;
        }

        injectType = type;
        injectUntil = now + durationMs;
    }

    static int activeInject(long now) {
        return now < injectUntil
                ? injectType
                : INJECT_NONE;
    }

    // The source publishes the event actually applied to its last frame.
    // UI must not predict stress windows or manual expiry between frames.
    static void recordAppliedInject(int scenario, int type) {
        if (isRunning() && scenario == scenarioIndex) {
            appliedInject = type;
        }
    }

    static int effectiveInject() {
        return isRunning() ? appliedInject : INJECT_NONE;
    }

    private static void clearInject() {
        appliedInject = INJECT_NONE;
        injectType = INJECT_NONE;
        injectUntil = 0L;
    }

    static void setEnabled(
            boolean value) {

        if (enabled == value) {
            return;
        }

        enabled = value;
        running = false;
        clearInject();
        revision++;
    }

    static void startScenario(
            int index) {

        if (!enabled ||
            index < 0 ||
            index >= baseCount() + 1) {

            return;
        }

        scenarioIndex = index;
        running = true;
        clearInject();
        revision++;
    }

    static void resetScenario() {
        if (!enabled) {
            return;
        }

        running = false;
        clearInject();
        revision++;
    }
}
