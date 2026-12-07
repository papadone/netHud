package com.nethud.app;

import android.net.NetworkCapabilities;

/*
 * SIM-2 deterministic sensor source.
 *
 * WEB моделирует production-интервалы start-to-start:
 *
 * - одновременно не более одной WEB-попытки;
 * - active: новый запуск не чаще 1 с;
 * - idle: новый запуск не чаще 4 с;
 * - WEB_FAIL = 5-секундный DEADLINE;
 * - outcome фиксируется в момент запуска;
 * - смена path отменяет незавершённую попытку.
 *
 * Результат публикуется на ближайшем 500-мс цикле
 * NetMonitor. Готовность определяется captured latency с jitter;
 * при latency >= 5 с срабатывает DEADLINE (при равенстве — тоже).
 *
 * DNS также последовательный и детерминированный:
 * active 4 с, idle 8 с, DEADLINE 5 с. Фиксированные интервалы
 * лежат в production-диапазонах 3–5 / 7–10 с. Выбор active/idle
 * в этой модели — по трафику фазы (>=1 KiB/s), а не по
 * FlowStabilityMonitor/trafficActiveUntil настоящего NetMonitor.
 */
final class SimulationSource {

    private static final long WEB_ACTIVE_INTERVAL_MS =
            1_000L;

    private static final long WEB_IDLE_INTERVAL_MS =
            4_000L;

    private static final long WEB_DEADLINE_MS =
            5_000L;

    private static final long DNS_ACTIVE_INTERVAL_MS =
            4_000L;

    private static final long DNS_IDLE_INTERVAL_MS =
            8_000L;

    private static final long DNS_DEADLINE_MS =
            5_000L;

    private static final double ACTIVE_TRAFFIC_BPS =
            1024.0;

    private long startedAt;
    private long previousAt;

    private long rxBytes;
    private long txBytes;

    private boolean havePathIdentity;
    private long lastNetworkHandle;
    private int lastTransport;
    private boolean lastVpnOn;

    private boolean webRunning;
    private boolean webEverLaunched;

    private long webLastLaunchAt;
    private long webAttemptStartedAt;
    private long webResultAt;

    private int webActiveTarget = -1;
    private int webCapturedMode;
    private long webCapturedLatency;
    private int nextWebTarget;

    private boolean dnsRunning;
    private long nextDnsLaunchAt;
    private long dnsResultAt;

    private int dnsActiveTarget = -1;
    private int dnsCapturedMode;
    private long dnsCapturedLatency;
    private int nextDnsTarget;

    void reset(
            long now) {

        startedAt = now;
        previousAt = now;

        rxBytes = 0L;
        txBytes = 0L;

        havePathIdentity = false;

        lastNetworkHandle = 0L;
        lastTransport = -1;
        lastVpnOn = false;

        resetWebSchedule();
        resetDnsSchedule();
    }

    Frame frame(
            long now,
            int scenario,
            boolean probesEnabled) {

        long elapsed =
                Math.max(
                        0L,
                        now - startedAt);

        /*
         * SIM-5: стресс-комбо живёт на огибающей
         * домашнего Wi-Fi, события генерятся ниже.
         */
        int phaseScenario =
                SimulationController.isStress(scenario)
                        ? SimulationController
                                .stressBaseIndex()
                        : scenario;

        SimulationScenario.Phase p =
                SimulationScenario.phaseAt(
                        phaseScenario,
                        elapsed);

        /*
         * SIM-3/SIM-5: инъекция события поверх фазы —
         * ручная или детерминированная стрессовая.
         */
        int inject =
                SimulationController.activeInject(now);

        if (inject ==
                SimulationController.INJECT_NONE &&
            SimulationController.isStress(scenario)) {

            inject = stressInject(elapsed);
        }

        if (inject !=
                SimulationController.INJECT_NONE) {

            p = applyInject(p, inject);
        }

        SimulationController.recordAppliedInject(scenario, inject);

        long dt =
                Math.max(
                        0L,
                        now - previousAt);

        previousAt = now;

        long tick = elapsed / 500L;

        long keyBase =
                (long) scenario * 1_000_003L;

        rxBytes +=
                Math.round(
                        jittered(
                                p.rxBps,
                                p.rateJitter,
                                keyBase + tick) *
                        dt /
                        1000.0);

        txBytes +=
                Math.round(
                        jittered(
                                p.txBps,
                                p.rateJitter,
                                keyBase + 500_000L + tick) *
                        dt /
                        1000.0);

        boolean pathChanged =
                updatePathIdentity(p);

        /*
         * Production при path change / PING OFF /
         * physical offline отменяет активные probes.
         */
        if (pathChanged ||
            !probesEnabled ||
            p.transport < 0) {

            resetWebSchedule();
            resetDnsSchedule();
        }

        boolean webStarted = false;
        long webStartedAt = 0L;

        boolean webDue = false;

        long webLatency =
                NetSnapshot.RESPONSE_UNKNOWN;

        int webTarget = -1;

        boolean webDeadline = false;
        boolean webPathReachable = false;

        String webErrorClass = null;

        boolean webFinishedThisFrame = false;

        if (probesEnabled &&
            p.transport >= 0) {

            /*
             * Сначала завершаем уже существующую попытку.
             * В этот же monitor tick новую не запускаем:
             * production callback тоже освобождает runner
             * раньше следующего monitor cycle.
             */
            if (webRunning &&
                now >= webResultAt) {

                webDue = true;

                webTarget =
                        webActiveTarget;

                if (webCapturedMode ==
                        SimulationScenario.WEB_FAIL) {

                    webLatency =
                            NetSnapshot.RESPONSE_LOSS;

                    webDeadline = true;
                    webPathReachable = false;
                    webErrorClass = "DEADLINE";

                } else {
                    webLatency =
                            webCapturedLatency;

                    webDeadline = false;
                    webPathReachable = true;
                }

                webRunning = false;

                webActiveTarget = -1;

                webAttemptStartedAt = 0L;
                webResultAt = 0L;

                webFinishedThisFrame = true;
            }

            if (!webRunning &&
                !webFinishedThisFrame &&
                p.webMode !=
                        SimulationScenario.WEB_SILENT &&
                canLaunchWeb(
                        now,
                        p)) {

                webRunning = true;
                webEverLaunched = true;

                webLastLaunchAt = now;
                webAttemptStartedAt = now;

                webActiveTarget =
                        nextWebTarget;

                nextWebTarget =
                        (nextWebTarget + 1)
                        % ResponseProbe.targetCount();

                webCapturedMode =
                        p.webMode;

                webCapturedLatency =
                        Math.max(
                                1L,
                                Math.round(
                                        jittered(
                                                p.webLatencyMs,
                                                p.latencyJitter,
                                                keyBase +
                                                700_000L +
                                                tick)));

                if (webCapturedLatency >= WEB_DEADLINE_MS) {
                    webCapturedMode = SimulationScenario.WEB_FAIL;
                }

                webResultAt =
                        now +
                        (webCapturedMode ==
                                SimulationScenario.WEB_FAIL
                                ? WEB_DEADLINE_MS
                                : webCapturedLatency);

                webStarted = true;
                webStartedAt = now;
            }
        }

        boolean dnsDue = false;

        long dnsLatency =
                NetSnapshot.RESPONSE_UNKNOWN;

        int dnsTarget = -1;

        boolean dnsDeadline = false;

        boolean dnsFinishedThisFrame = false;

        if (probesEnabled &&
            p.transport >= 0) {

            if (dnsRunning &&
                now >= dnsResultAt) {

                dnsDue = true;

                dnsTarget =
                        dnsActiveTarget;

                if (dnsCapturedMode ==
                        SimulationScenario.DNS_FAIL) {

                    dnsLatency =
                            NetSnapshot.RESPONSE_LOSS;

                    dnsDeadline = true;

                } else {
                    dnsLatency =
                            dnsCapturedLatency;

                    dnsDeadline = false;
                }

                dnsRunning = false;

                dnsActiveTarget = -1;
                dnsResultAt = 0L;

                dnsFinishedThisFrame = true;
            }

            /*
             * Как production DNS: первый запуск не сразу.
             * В SIM вместо random диапазона берём фиксированное
             * детерминированное значение внутри production range.
             */
            if (nextDnsLaunchAt == 0L) {
                nextDnsLaunchAt =
                        now +
                        dnsInterval(p);
            }

            if (!dnsRunning &&
                !dnsFinishedThisFrame &&
                p.dnsMode !=
                        SimulationScenario.DNS_SILENT &&
                now >= nextDnsLaunchAt) {

                dnsRunning = true;

                dnsActiveTarget =
                        nextDnsTarget;

                nextDnsTarget =
                        (nextDnsTarget + 1)
                        % DnsProbe.targetCount();

                dnsCapturedMode =
                        p.dnsMode;

                dnsCapturedLatency =
                        Math.max(
                                1L,
                                Math.round(
                                        jittered(
                                                p.dnsLatencyMs,
                                                p.latencyJitter,
                                                keyBase +
                                                900_000L +
                                                tick)));

                if (dnsCapturedLatency >= DNS_DEADLINE_MS) {
                    dnsCapturedMode = SimulationScenario.DNS_FAIL;
                }

                dnsResultAt =
                        now +
                        (dnsCapturedMode ==
                                SimulationScenario.DNS_FAIL
                                ? DNS_DEADLINE_MS
                                : dnsCapturedLatency);

                nextDnsLaunchAt =
                        now +
                        dnsInterval(p);
            }
        }

        return new Frame(
                p.transport,
                iface(p.transport),

                p.vpnOn,
                p.vpnOn
                        ? "sim-tun0"
                        : null,

                p.transport ==
                        NetworkCapabilities.TRANSPORT_CELLULAR
                        ? "SIM LTE"
                        : "",

                p.networkHandle,
                p.validated,

                rxBytes,
                txBytes,

                webStarted,
                webStartedAt,

                webDue,
                webLatency,
                webTarget,

                webDeadline,
                webPathReachable,
                webErrorClass,

                dnsDue,
                dnsLatency,
                dnsTarget,
                dnsDeadline);
    }

    private boolean canLaunchWeb(
            long now,
            SimulationScenario.Phase p) {

        if (!webEverLaunched) {
            return true;
        }

        return now - webLastLaunchAt >=
                webInterval(p);
    }

    private long webInterval(
            SimulationScenario.Phase p) {

        return isTrafficActive(p)
                ? WEB_ACTIVE_INTERVAL_MS
                : WEB_IDLE_INTERVAL_MS;
    }

    private long dnsInterval(
            SimulationScenario.Phase p) {

        return isTrafficActive(p)
                ? DNS_ACTIVE_INTERVAL_MS
                : DNS_IDLE_INTERVAL_MS;
    }

    /*
     * Детерминированный шум: splitmix64-хеш от ключа.
     * Нет скрытого состояния — значение зависит только
     * от (сценарий, такт, канал), любой прогон
     * воспроизводит ту же последовательность.
     * Сглаживание тремя отводами даёт окрашенный шум,
     * похожий на реальный трафик, а не белый дребезг.
     */
    private static double noise(long key) {
        long z = key * 0x9E3779B97F4A7C15L;
        z ^= z >>> 29;
        z *= 0xBF58476D1CE4E5B9L;
        z ^= z >>> 32;
        return ((z >>> 11) / (double) (1L << 53)) * 2.0 - 1.0;
    }

    private static double smoothNoise(long key) {
        return 0.5 * noise(key) +
               0.3 * noise(key - 1) +
               0.2 * noise(key - 2);
    }

    /*
     * SIM-3/5: модификация фазы событием. DROP —
     * транспорт минус; SPIKE — задержки x4 с потолком
     * под дедлайном; FREEZE — нулевые скорости;
     * LOSS — пробы в отказ.
     */
    private static SimulationScenario.Phase
            applyInject(
                    SimulationScenario.Phase p,
                    int inject) {

        boolean drop =
                inject ==
                SimulationController.INJECT_DROP;

        boolean spike =
                inject ==
                SimulationController.INJECT_SPIKE;

        boolean freeze =
                inject ==
                SimulationController.INJECT_FREEZE;

        boolean loss =
                inject ==
                SimulationController.INJECT_LOSS;

        /*
         * Просадка по шкале владельца: падение 55%.
         * Сглаженное дно ~0.45–0.5 — зона UNSTABLE
         * (0.40..0.60), фриз не задевается.
         */
        boolean dip =
                inject ==
                SimulationController.INJECT_DIP;

        return new SimulationScenario.Phase(
                p.durationMs,
                drop ? -1 : p.transport,
                p.vpnOn,
                p.networkHandle,
                drop ? false : p.validated,
                /*
                 * Фриз = остановка при живом потоке:
                 * подтекание ~5% (TCP-ретраи), как в
                 * каноне LONG_FREEZE. Ноль дал бы IDLE.
                 */
                freeze
                        ? p.rxBps * 0.05
                        : dip
                                ? p.rxBps * 0.45
                                : p.rxBps,
                freeze
                        ? p.txBps * 0.05
                        : dip
                                ? p.txBps * 0.45
                                : p.txBps,
                loss
                        ? SimulationScenario.WEB_FAIL
                        : p.webMode,
                spike
                        ? Math.min(
                                4_500L,
                                p.webLatencyMs * 4)
                        : p.webLatencyMs,
                loss
                        ? SimulationScenario.DNS_FAIL
                        : p.dnsMode,
                spike
                        ? Math.min(
                                4_500L,
                                p.dnsLatencyMs * 4)
                        : p.dnsLatencyMs,
                p.rateJitter,
                p.latencyJitter);
    }

    /*
     * Отдельный splitmix64 для стресс-расписания:
     * шумовой хеш огибающей не трогаем.
     */
    private static long stressMix(long key) {
        long z =
                key + 0x9E3779B97F4A7C15L;

        z =
                (z ^ (z >>> 30)) *
                0xBF58476D1CE4E5B9L;

        z =
                (z ^ (z >>> 27)) *
                0x94D049BB133111EBL;

        return z ^ (z >>> 31);
    }

    /*
     * SIM-5: детерминированный генератор событий.
     * Окно 25 с; внутри окна — случайные тип, сдвиг
     * и длительность от splitmix64(номер окна).
     * Любой прогон бит-в-бит повторяет предыдущий.
     */
    private static int stressInject(long elapsed) {
        long window = elapsed / 25_000L;
        long h = stressMix(window);

        long offset =
                Math.floorMod(h >>> 8, 12_000L);

        long duration =
                4_000L +
                Math.floorMod(h >>> 24, 4_500L);

        long inWindow = elapsed % 25_000L;

        if (inWindow < offset ||
            inWindow >= offset + duration) {

            return SimulationController.INJECT_NONE;
        }

        return 1 + (int) Math.floorMod(h >>> 40, 5L);
    }

    private static double jittered(
            double base,
            double amplitude,
            long key) {

        if (amplitude <= 0.0 || base <= 0.0) {
            return base;
        }

        double value =
                base * (1.0 + amplitude * smoothNoise(key));

        return Math.max(0.0, value);
    }

    private boolean isTrafficActive(
            SimulationScenario.Phase p) {

        return p.rxBps + p.txBps >=
                ACTIVE_TRAFFIC_BPS;
    }

    private boolean updatePathIdentity(
            SimulationScenario.Phase p) {

        if (!havePathIdentity) {
            havePathIdentity = true;

            lastNetworkHandle =
                    p.networkHandle;

            lastTransport =
                    p.transport;

            lastVpnOn =
                    p.vpnOn;

            return false;
        }

        boolean changed =
                lastNetworkHandle !=
                        p.networkHandle ||

                lastTransport !=
                        p.transport ||

                lastVpnOn !=
                        p.vpnOn;

        lastNetworkHandle =
                p.networkHandle;

        lastTransport =
                p.transport;

        lastVpnOn =
                p.vpnOn;

        return changed;
    }

    private void resetWebSchedule() {
        webRunning = false;
        webEverLaunched = false;

        webLastLaunchAt = 0L;
        webAttemptStartedAt = 0L;
        webResultAt = 0L;

        webActiveTarget = -1;

        webCapturedMode =
                SimulationScenario.WEB_OK;

        webCapturedLatency = 0L;

        nextWebTarget = 0;
    }

    private void resetDnsSchedule() {
        dnsRunning = false;

        nextDnsLaunchAt = 0L;
        dnsResultAt = 0L;

        dnsActiveTarget = -1;

        dnsCapturedMode =
                SimulationScenario.DNS_OK;

        dnsCapturedLatency = 0L;

        nextDnsTarget = 0;
    }

    private String iface(
            int t) {

        if (t ==
                NetworkCapabilities.TRANSPORT_WIFI) {

            return "sim-wifi0";
        }

        if (t ==
                NetworkCapabilities.TRANSPORT_CELLULAR) {

            return "sim-rmnet0";
        }

        if (t ==
                NetworkCapabilities.TRANSPORT_ETHERNET) {

            return "sim-eth0";
        }

        return null;
    }

    static final class Frame {

        final int physicalTransport;

        final int webTarget;
        final int dnsTarget;

        final String physicalIface;
        final String vpnIface;
        final String operatorName;
        final String webErrorClass;

        final boolean vpnOn;
        final boolean validated;

        final boolean webStarted;
        final long webAttemptStartedAt;

        final boolean webDue;
        final boolean webDeadline;
        final boolean webPathReachable;

        final boolean dnsDue;
        final boolean dnsDeadline;

        final long networkHandle;

        final long rxBytes;
        final long txBytes;

        final long webLatency;
        final long dnsLatency;

        Frame(
                int tr,
                String pi,

                boolean vpn,
                String vi,

                String op,

                long nh,
                boolean val,

                long rx,
                long tx,

                boolean ws,
                long wsa,

                boolean wd,
                long wl,
                int wt,

                boolean deadline,
                boolean reachable,
                String err,

                boolean dd,
                long dl,
                int dt,

                boolean ddeadline) {

            physicalTransport = tr;
            physicalIface = pi;

            vpnOn = vpn;
            vpnIface = vi;

            operatorName = op;

            networkHandle = nh;
            validated = val;

            rxBytes = rx;
            txBytes = tx;

            webStarted = ws;
            webAttemptStartedAt = wsa;

            webDue = wd;
            webLatency = wl;
            webTarget = wt;

            webDeadline = deadline;
            webPathReachable = reachable;
            webErrorClass = err;

            dnsDue = dd;
            dnsLatency = dl;
            dnsTarget = dt;
            dnsDeadline = ddeadline;
        }
    }
}
