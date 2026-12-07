package com.nethud.app;

/*
 * Регрессионный набор S5 (страховка перед объединением цепочек).
 *
 * Гоняет одиннадцать сценариев SIM через РЕАЛЬНЫЕ классы:
 * SimulationSource -> ChannelStateClassifier ->
 * ChannelStateStabilizer -> QualityClassifier
 * (+ LatencyBaseline), и сверяет с таблицей ожиданий.
 *
 * Модель монитора честная: display-окно 2 с, пробы через
 * боевую временную модель источника, сброс проб при потере
 * транспорта, сброс норм задержек при смене физического пути.
 *
 * Rate-ветка (FlowStabilityMonitor) воспроизводится
 * НАТИВНО: рабочие уровни живут внутри компонента,
 * сценарный реплей кормит его теми же данными, что
 * production. Отдельный юнит с прямой подачей
 * (rateMonitorTimeline) закрывает граничные времена
 * подтверждений и меток.
 *
 * Запуск: bash test.sh (из корня проекта).
 * Выход: PASS/FAIL по каждому сценарию, код возврата 0/1.
 */
public final class RegressionSuite {

    private static final long TICK_MS = 500L;

    private static int failures;
    private static StringBuilder scenarioLog;

    /* ==================== реплей ==================== */

    private static final class Replay {
        int ticks;
        long[] time;
        int[] channel;
        int[] quality;
        long[] dns;
        long[] https;
        boolean[] transportUp;
    }

    private static int scenarioIndex(String id) {
        String[] names = SimulationScenario.names();
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(id)) {
                return i;
            }
        }
        throw new IllegalStateException(
                "scenario not found: " + id);
    }

    private static long scenarioDuration(int idx) {
        SimulationScenario.Phase last =
                SimulationScenario.phaseAt(
                        idx,
                        Long.MAX_VALUE / 2);

        long total = 0L;

        while (true) {
            SimulationScenario.Phase ph =
                    SimulationScenario.phaseAt(idx, total);

            total += ph.durationMs;

            if (ph == last) {
                return total;
            }
        }
    }

    private static Replay replay(String id) {
        int idx = scenarioIndex(id);
        long total = scenarioDuration(idx);
        int ticks = (int) (total / TICK_MS) + 1;

        Replay r = new Replay();
        r.ticks = ticks;
        r.time = new long[ticks];
        r.channel = new int[ticks];
        r.quality = new int[ticks];
        r.dns = new long[ticks];
        r.https = new long[ticks];
        r.transportUp = new boolean[ticks];

        SimulationSource src = new SimulationSource();
        long t0 = 1_000_000L;
        src.reset(t0);

        ChannelStateStabilizer stab =
                new ChannelStateStabilizer();

        FlowStabilityMonitor flow =
                new FlowStabilityMonitor();
        flow.reset();

        LatencyBaseline dnsBl = new LatencyBaseline();
        LatencyBaseline ttfbBl = new LatencyBaseline();

        long dnsNow = NetSnapshot.RESPONSE_UNKNOWN;
        long httpsNow = NetSnapshot.RESPONSE_UNKNOWN;

        long prevRx = 0L;
        long prevTx = 0L;
        long prevT = t0;

        int lastTransport = Integer.MIN_VALUE;
        long lastHandle = Long.MIN_VALUE;

        java.util.ArrayDeque<double[]> window =
                new java.util.ArrayDeque<>();

        java.util.ArrayDeque<double[]> qwindow =
                new java.util.ArrayDeque<>();

        for (int k = 0; k < ticks; k++) {
            long now = t0 + (long) k * TICK_MS;

            SimulationSource.Frame f =
                    src.frame(now, idx, true);

            boolean up = f.physicalTransport >= 0;

            if (f.physicalTransport != lastTransport ||
                (up && f.networkHandle != lastHandle)) {

                if (!up) {
                    /*
                     * Потеря транспорта: пробы в UNKNOWN,
                     * как в NetMonitor. Нормы живут.
                     */
                    dnsNow = NetSnapshot.RESPONSE_UNKNOWN;
                    httpsNow = NetSnapshot.RESPONSE_UNKNOWN;
                } else if (lastTransport != Integer.MIN_VALUE) {
                    /*
                     * Новый физический путь: нормы прежнего
                     * канала не переносятся.
                     */
                    dnsBl.reset();
                    ttfbBl.reset();
                    dnsNow = NetSnapshot.RESPONSE_UNKNOWN;
                    httpsNow = NetSnapshot.RESPONSE_UNKNOWN;
                }

                lastTransport = f.physicalTransport;
                lastHandle = f.networkHandle;
            }

            if (f.dnsDue) {
                dnsNow = f.dnsLatency;
            }

            if (f.webDue) {
                httpsNow = f.webLatency;
            }

            double dt = (now - prevT) / 1000.0;

            double instRx =
                    dt > 0 ? (f.rxBytes - prevRx) / dt : 0;

            double instTx =
                    dt > 0 ? (f.txBytes - prevTx) / dt : 0;

            prevRx = f.rxBytes;
            prevTx = f.txBytes;
            prevT = now;

            window.addLast(
                    new double[] { now, instRx, instTx });

            qwindow.addLast(
                    new double[] { now, instRx, instTx });

            while (!window.isEmpty() &&
                   now - window.peekFirst()[0] > 2000) {
                window.removeFirst();
            }

            while (!qwindow.isEmpty() &&
                   now - qwindow.peekFirst()[0] > 6000) {
                qwindow.removeFirst();
            }

            double rx = 0;
            double tx = 0;
            int n = 0;

            for (double[] w : window) {
                rx += w[1];
                tx += w[2];
                n++;
            }

            if (n > 0) {
                rx /= n;
                tx /= n;
            }

            int raw = ChannelStateClassifier.classify(
                    rx,
                    tx,
                    !up,
                    dnsNow == NetSnapshot.RESPONSE_LOSS,
                    httpsNow == NetSnapshot.RESPONSE_LOSS);

            int channel = stab.stabilize(raw, !up);

            double qrx = 0;
            double qtx = 0;
            int qn = 0;

            for (double[] w : qwindow) {
                qrx += w[1];
                qtx += w[2];
                qn++;
            }

            if (qn > 0) {
                qrx /= qn;
                qtx /= qn;
            }

            flow.updateSample(
                    now, f.rxBytes, f.txBytes, false);

            flow.observe(
                    now,
                    channel,
                    stab.candidateState() >= 0,
                    stab.lastCommitChanged(),
                    qrx,
                    qtx,
                    !up);

            dnsBl.observe(dnsNow);
            ttfbBl.observe(httpsNow);

            int quality = QualityClassifier.classify(
                    channel,
                    flow.getState() ==
                            FlowStabilityMonitor.FREEZE,
                    flow.getState() ==
                            FlowStabilityMonitor.UNSTABLE,
                    dnsNow,
                    httpsNow,
                    dnsBl.value(),
                    ttfbBl.value());

            r.time[k] = now - t0;
            r.channel[k] = channel;
            r.quality[k] = quality;
            r.dns[k] = dnsNow;
            r.https[k] = httpsNow;
            r.transportUp[k] = up;
        }

        return r;
    }

    /* ==================== проверки ==================== */

    private static void check(
            String name,
            boolean condition,
            String actual) {

        if (condition) {
            scenarioLog.append("    ok   ")
                    .append(name)
                    .append('\n');
        } else {
            failures++;
            scenarioLog.append("    FAIL ")
                    .append(name)
                    .append("  [")
                    .append(actual)
                    .append("]\n");
        }
    }

    private static double share(
            Replay r,
            int verdict,
            long fromMs,
            long toMs) {

        int hit = 0;
        int all = 0;

        for (int k = 0; k < r.ticks; k++) {
            if (r.time[k] < fromMs ||
                r.time[k] >= toMs) {
                continue;
            }

            all++;

            if (r.quality[k] == verdict) {
                hit++;
            }
        }

        return all == 0 ? 0.0 : (double) hit / all;
    }

    private static double channelShare(
            Replay r,
            int state,
            long fromMs,
            long toMs) {

        int hit = 0;
        int all = 0;

        for (int k = 0; k < r.ticks; k++) {
            if (r.time[k] < fromMs ||
                r.time[k] >= toMs) {
                continue;
            }

            all++;

            if (r.channel[k] == state) {
                hit++;
            }
        }

        return all == 0 ? 0.0 : (double) hit / all;
    }

    private static int episodes(Replay r, int verdict) {
        int count = 0;
        boolean in = false;

        for (int k = 0; k < r.ticks; k++) {
            boolean is = r.quality[k] == verdict;

            if (is && !in) {
                count++;
            }

            in = is;
        }

        return count;
    }

    private static long longestRunMs(
            Replay r,
            int verdict) {

        long best = 0;
        long start = -1;

        for (int k = 0; k < r.ticks; k++) {
            if (r.quality[k] == verdict) {
                if (start < 0) {
                    start = r.time[k];
                }

                best = Math.max(
                        best,
                        r.time[k] - start + TICK_MS);
            } else {
                start = -1;
            }
        }

        return best;
    }

    private static boolean allInInterval(
            Replay r,
            int verdict,
            long fromMs,
            long toMs) {

        for (int k = 0; k < r.ticks; k++) {
            if (r.time[k] < fromMs ||
                r.time[k] >= toMs) {
                continue;
            }

            if (r.quality[k] != verdict) {
                return false;
            }
        }

        return true;
    }

    private static String pct(double v) {
        return String.format(
                java.util.Locale.ROOT,
                "%.0f%%",
                v * 100.0);
    }

    /* ==================== сценарии ==================== */

    private static void scenario(
            String id,
            java.util.function.Consumer<Replay> checks) {

        scenarioLog = new StringBuilder();
        int before = failures;

        Replay r = replay(id);
        checks.accept(r);

        System.out.println(
                (failures == before ? "PASS " : "FAIL ") +
                id +
                " (" + (r.time[r.ticks - 1] / 1000) + " c)");

        System.out.print(scenarioLog);
    }

    private static void runScenarios() {
        final int OK = QualityClassifier.OK;
        final int WA = QualityClassifier.WARNING;
        final int FR = QualityClassifier.FREEZE;
        final int ER = QualityClassifier.ERROR;

        scenario("PERFECT_NETWORK", r -> {
            check("OK >= 95% после прогрева",
                    share(r, OK, 3_000, 60_000) >= 0.95,
                    pct(share(r, OK, 3_000, 60_000)));
            check("канал DOWNLOAD >= 90%",
                    channelShare(r,
                            ChannelStateClassifier.DOWNLOAD,
                            3_000, 60_000) >= 0.90,
                    pct(channelShare(r,
                            ChannelStateClassifier.DOWNLOAD,
                            3_000, 60_000)));
            check("ни одного WARNING/FREEZE/ERROR",
                    episodes(r, WA) == 0 &&
                    episodes(r, FR) == 0 &&
                    episodes(r, ER) == 0,
                    "wa=" + episodes(r, WA) +
                    " fr=" + episodes(r, FR) +
                    " er=" + episodes(r, ER));
        });

        scenario("REAL_HOME_WIFI", r -> {
            check("OK >= 85%",
                    share(r, OK, 3_000, 60_000) >= 0.85,
                    pct(share(r, OK, 3_000, 60_000)));
            check("WARNING-эпизодов 1..2 (WEB-ошибка)",
                    episodes(r, WA) >= 1 &&
                    episodes(r, WA) <= 2,
                    "wa=" + episodes(r, WA));
            check("без FREEZE/ERROR",
                    episodes(r, FR) == 0 &&
                    episodes(r, ER) == 0,
                    "fr=" + episodes(r, FR) +
                    " er=" + episodes(r, ER));
        });

        scenario("CONGESTED_WIFI", r -> {
            check("WARNING >= 30% в деградации [23..53]",
                    share(r, WA, 23_000, 53_000) >= 0.30,
                    pct(share(r, WA, 23_000, 53_000)));
            check("непрерывный WARNING >= 8 c",
                    longestRunMs(r, WA) >= 8_000,
                    longestRunMs(r, WA) + " ms");
            check("без FREEZE/ERROR",
                    episodes(r, FR) == 0 &&
                    episodes(r, ER) == 0,
                    "fr=" + episodes(r, FR) +
                    " er=" + episodes(r, ER));
        });

        scenario("WEAK_SIGNAL", r -> {
            /*
             * Семантика rate-машины (подтверждена на
             * устройстве): при входе в UNSTABLE рабочий
             * уровень замораживается, устойчивый спуск
             * ниже его половины — честный FREEZE.
             * Плавная деградация до 22% даёт ровно один
             * фриз на дне; WARNING живёт на спуске.
             */
            check("WARNING на спуске [17..30]",
                    share(r, WA, 17_000, 30_000) > 0.10,
                    pct(share(r, WA, 17_000, 30_000)));
            check("ровно один FREEZE на дне",
                    episodes(r, FR) == 1 &&
                    share(r, FR, 26_000, 47_000) > 0.0,
                    "fr=" + episodes(r, FR));
            check("восстановление: OK >= 90% в конце",
                    share(r, OK, 52_000, 60_000) >= 0.90,
                    pct(share(r, OK, 52_000, 60_000)));
            check("без ERROR",
                    episodes(r, ER) == 0,
                    "er=" + episodes(r, ER));
        });

        scenario("PACKET_LOSS", r -> {
            check("WARNING-эпизодов >= 3 (потери)",
                    episodes(r, WA) >= 3,
                    "wa=" + episodes(r, WA));
            check("канал DOWNLOAD >= 90% (скорость жива)",
                    channelShare(r,
                            ChannelStateClassifier.DOWNLOAD,
                            3_000, 60_000) >= 0.90,
                    pct(channelShare(r,
                            ChannelStateClassifier.DOWNLOAD,
                            3_000, 60_000)));
            check("без FREEZE/ERROR",
                    episodes(r, FR) == 0 &&
                    episodes(r, ER) == 0,
                    "fr=" + episodes(r, FR) +
                    " er=" + episodes(r, ER));
        });

        scenario("MICRO_FREEZES", r -> {
            check("ровно три FREEZE-эпизода",
                    episodes(r, FR) == 3,
                    "fr=" + episodes(r, FR));
            check("FREEZE в обвале 1 [20..27]",
                    share(r, FR, 20_000, 27_000) > 0.0,
                    pct(share(r, FR, 20_000, 27_000)));
            check("FREEZE в обвале 2 [40..47]",
                    share(r, FR, 40_000, 47_000) > 0.0,
                    pct(share(r, FR, 40_000, 47_000)));
            check("FREEZE в обвале 3 [60..67]",
                    share(r, FR, 60_000, 67_000) > 0.0,
                    pct(share(r, FR, 60_000, 67_000)));
            check("без ERROR",
                    episodes(r, ER) == 0,
                    "er=" + episodes(r, ER));
        });

        scenario("LONG_FREEZE", r -> {
            check("FREEZE-полоса >= 15 c",
                    longestRunMs(r, FR) >= 15_000,
                    longestRunMs(r, FR) + " ms");
            check("FREEZE начинается в [18..32]",
                    share(r, FR, 18_000, 32_000) > 0.0,
                    pct(share(r, FR, 18_000, 32_000)));
            check("восстановление: OK >= 80% в конце",
                    share(r, OK, 50_000, 60_000) >= 0.80,
                    pct(share(r, OK, 50_000, 60_000)));
            check("без ERROR",
                    episodes(r, ER) == 0,
                    "er=" + episodes(r, ER));
        });

        scenario("NETWORK_HANDOFF", r -> {
            check("ERROR мгновенно при обрыве (t=18.5)",
                    allInInterval(r, ER, 18_500, 19_000),
                    "не ERROR в [18.5..19.0]");
            check("ERROR уходит не позже чем через 8 c LTE",
                    share(r, ER, 30_000, 50_000) == 0.0,
                    pct(share(r, ER, 30_000, 50_000)));
            check("после смены пути нет шторма WARNING",
                    share(r, WA, 30_000, 50_000) <= 0.20,
                    pct(share(r, WA, 30_000, 50_000)));
            check("конец: OK >= 80%",
                    share(r, OK, 42_000, 50_000) >= 0.80,
                    pct(share(r, OK, 42_000, 50_000)));
        });

        scenario("NO_INTERNET", r -> {
            check("ERROR сплошной в [11..44]",
                    allInInterval(r, ER, 11_000, 44_000),
                    pct(share(r, ER, 11_000, 44_000)));
            check("ERROR мгновенно (t=10.0..10.5)",
                    allInInterval(r, ER, 10_000, 10_500),
                    "не ERROR сразу после обрыва");
            check("конец: OK >= 80%",
                    share(r, OK, 52_000, 60_000) >= 0.80,
                    pct(share(r, OK, 52_000, 60_000)));
        });

        scenario("IDLE_BACKGROUND", r -> {
            check("канал IDLE >= 90%",
                    channelShare(r,
                            ChannelStateClassifier.IDLE,
                            3_000, 60_000) >= 0.90,
                    pct(channelShare(r,
                            ChannelStateClassifier.IDLE,
                            3_000, 60_000)));
            check("ни одного ложного WARNING/FREEZE/ERROR",
                    episodes(r, WA) == 0 &&
                    episodes(r, FR) == 0 &&
                    episodes(r, ER) == 0,
                    "wa=" + episodes(r, WA) +
                    " fr=" + episodes(r, FR) +
                    " er=" + episodes(r, ER));
        });

        scenario("MOBILE_FIELD_NETWORK", r -> {
            check("ровно один ERROR-эпизод (обрыв)",
                    episodes(r, ER) == 1,
                    "er=" + episodes(r, ER));
            check("длительность обрыва 3..9 c",
                    longestRunMs(r, ER) >= 3_000 &&
                    longestRunMs(r, ER) <= 9_000,
                    longestRunMs(r, ER) + " ms");
            check("WARNING присутствует",
                    episodes(r, WA) >= 1,
                    "wa=" + episodes(r, WA));
            check("без FREEZE",
                    episodes(r, FR) == 0,
                    "fr=" + episodes(r, FR));
            check("конец: OK >= 70%",
                    share(r, OK, 54_000, 61_000) >= 0.70,
                    pct(share(r, OK, 54_000, 61_000)));
        });
    }

    /* ==================== юниты ==================== */

    private static void unit(
            String name,
            boolean condition,
            String actual) {

        if (condition) {
            System.out.println("    ok   " + name);
        } else {
            failures++;
            System.out.println(
                    "    FAIL " + name +
                    "  [" + actual + "]");
        }
    }

    private static void channelTruthTable() {
        System.out.println("UNIT ChannelStateClassifier");

        final int IDLE = ChannelStateClassifier.IDLE;
        final int DL = ChannelStateClassifier.DOWNLOAD;
        final int UL = ChannelStateClassifier.UPLOAD;
        final int BI = ChannelStateClassifier.BIDIRECTIONAL;
        final int NO = ChannelStateClassifier.NO_INTERNET;

        int[][] cases = {
            // rx, tx, off, dnsF, httpsF, expect
            { 0, 0, 0, 0, 0, IDLE },
            { 9999, 9999, 0, 0, 0, IDLE },
            { 500_000, 20_000, 0, 0, 0, DL },
            { 500_000, 5_000, 0, 0, 0, DL },
            { 12_000, 9_000, 0, 0, 0, DL },
            { 20_000, 500_000, 0, 0, 0, UL },
            { 9_000, 12_000, 0, 0, 0, UL },
            { 100_000, 80_000, 0, 0, 0, BI },
            { 30_000, 10_000, 0, 0, 0, DL },
            { 10_000, 0, 0, 0, 0, DL },
            { 0, 0, 1, 0, 0, NO },
            { 500_000, 500_000, 1, 0, 0, NO },
            { 0, 0, 0, 1, 1, NO },
            { 0, 0, 0, 1, 0, IDLE },
            { 50_000, 0, 0, 1, 1, DL },
        };

        for (int[] c : cases) {
            int got = ChannelStateClassifier.classify(
                    c[0], c[1],
                    c[2] == 1, c[3] == 1, c[4] == 1);

            unit("classify(" + c[0] + "," + c[1] + "," +
                            c[2] + "," + c[3] + "," + c[4] + ")",
                    got == c[5],
                    "got=" + got + " expect=" + c[5]);
        }
    }

    private static void qualityTruthTable() {
        System.out.println("UNIT QualityClassifier");

        final int IDLE = ChannelStateClassifier.IDLE;
        final int DL = ChannelStateClassifier.DOWNLOAD;
        final int NO = ChannelStateClassifier.NO_INTERNET;

        unit("норма -> OK",
                QualityClassifier.classify(
                        DL, false, false,
                        60, 400, 300, 800) ==
                        QualityClassifier.OK, "");

        unit("NO_INTERNET -> ERROR",
                QualityClassifier.classify(
                        NO, false, false,
                        50, 300, 300, 800) ==
                        QualityClassifier.ERROR, "");

        unit("rate-фриз -> FREEZE",
                QualityClassifier.classify(
                        DL, true, false,
                        100, 500, 300, 800) ==
                        QualityClassifier.FREEZE, "");

        unit("обе пробы LOSS при живом канале -> FREEZE",
                QualityClassifier.classify(
                        DL, false, false,
                        -1, -1, 300, 800) ==
                        QualityClassifier.FREEZE, "");

        unit("одна проба LOSS -> WARNING",
                QualityClassifier.classify(
                        DL, false, false,
                        -1, 700, 300, 800) ==
                        QualityClassifier.WARNING, "");

        unit("медленно относительно нормы -> WARNING",
                QualityClassifier.classify(
                        DL, false, false,
                        400, 9_000, 300, 3_400) ==
                        QualityClassifier.WARNING, "");

        unit("медленный, но стабильный канал -> OK",
                QualityClassifier.classify(
                        DL, false, false,
                        400, 4_000, 300, 3_400) ==
                        QualityClassifier.OK, "");

        unit("выше 2.5x, но ниже пола -> OK",
                QualityClassifier.classify(
                        IDLE, false, false,
                        700, 500, 250, 800) ==
                        QualityClassifier.OK, "");

        unit("холодная норма, потолок не пробит -> OK",
                QualityClassifier.classify(
                        DL, false, false,
                        300, 5_000, -1, -1) ==
                        QualityClassifier.OK, "");

        unit("холодная норма, потолок пробит -> WARNING",
                QualityClassifier.classify(
                        DL, false, false,
                        300, 6_500, -1, -1) ==
                        QualityClassifier.WARNING, "");

        unit("нет данных + IDLE -> UNKNOWN",
                QualityClassifier.classify(
                        IDLE, false, false,
                        -2, -2, -1, -1) ==
                        QualityClassifier.UNKNOWN, "");

        unit("нет данных + трафик -> OK",
                QualityClassifier.classify(
                        DL, false, false,
                        -2, -2, -1, -1) ==
                        QualityClassifier.OK, "");
    }

    private static int driveFlow(
            FlowStabilityMonitor m,
            long now,
            long[] bytesRef,
            double rateBps,
            int channel,
            boolean justChanged) {

        bytesRef[0] += Math.round(rateBps * 0.5);

        m.updateSample(now, bytesRef[0], 0L, false);

        m.observe(
                now,
                channel,
                false,
                justChanged,
                rateBps,
                0.0,
                false);

        return m.getState();
    }

    private static void rateMonitorTimeline() {
        System.out.println(
                "UNIT FlowStabilityMonitor (rate)");

        FlowStabilityMonitor m =
                new FlowStabilityMonitor();
        m.reset();

        long t0 = 100_000L;
        double working = 6_000_000.0;
        long[] bytes = { 0L };

        long freezeAt = -1;
        long freezeSince = -1;
        long normalAt = -1;
        long normalSince = -1;

        for (int i = 0; i < 120; i++) {
            long now = t0 + i * 500L;

            double rate =
                    (i >= 60 && i < 70)
                            ? working * 0.05
                            : working;

            driveFlow(
                    m,
                    now,
                    bytes,
                    rate,
                    ChannelStateClassifier.DOWNLOAD,
                    i == 0);

            if (m.hasStateChanged()) {
                if (m.getState() ==
                        FlowStabilityMonitor.FREEZE) {
                    freezeAt = now;
                    freezeSince =
                            m.lastTransitionSince();
                } else if (m.getState() ==
                        FlowStabilityMonitor.NORMAL &&
                        freezeAt > 0) {
                    normalAt = now;
                    normalSince =
                            m.lastTransitionSince();
                }
            }
        }

        long collapse = t0 + 60 * 500L;
        long recovery = t0 + 70 * 500L;

        unit("рабочий уровень набрался до обвала",
                freezeAt > 0,
                "freeze не сработал");

        unit("FREEZE подтверждён через ~2 c",
                freezeAt >= collapse + 1_500 &&
                freezeAt <= collapse + 3_000,
                "dt=" + (freezeAt - collapse));

        unit("метка FREEZE = фактический обвал",
                freezeSince == collapse,
                "d=" + (freezeSince - collapse));

        unit("NORMAL подтверждён через ~2.5 c",
                normalAt >= recovery + 2_000 &&
                normalAt <= recovery + 3_500,
                "dt=" + (normalAt - recovery));

        unit("метка NORMAL = фактический подъём",
                normalSince == recovery,
                "d=" + (normalSince - recovery));

        /* Частичная просадка: UNSTABLE без FREEZE. */
        FlowStabilityMonitor u =
                new FlowStabilityMonitor();
        u.reset();

        long[] ub = { 0L };
        boolean sawFreeze = false;
        boolean sawUnstable = false;

        for (int i = 0; i < 90; i++) {
            long now = t0 + i * 500L;

            double rate =
                    (i >= 50)
                            ? working * 0.50
                            : working;

            int st = driveFlow(
                    u,
                    now,
                    ub,
                    rate,
                    ChannelStateClassifier.DOWNLOAD,
                    i == 0);

            if (st == FlowStabilityMonitor.FREEZE) {
                sawFreeze = true;
            }

            if (st == FlowStabilityMonitor.UNSTABLE) {
                sawUnstable = true;
            }
        }

        unit("просадка до 65% -> UNSTABLE без FREEZE",
                sawUnstable && !sawFreeze,
                "unstable=" + sawUnstable +
                        " freeze=" + sawFreeze);
    }

    /* ==================== main ==================== */

    public static void main(String[] args) {
        System.out.println(
                "NetHUD S5 regression suite");
        System.out.println(
                "==========================");

        channelTruthTable();
        qualityTruthTable();
        rateMonitorTimeline();

        System.out.println();
        runScenarios();

        System.out.println();
        System.out.println(
                failures == 0
                        ? "ALL PASSED"
                        : failures + " FAILED");

        System.exit(failures == 0 ? 0 : 1);
    }
}
