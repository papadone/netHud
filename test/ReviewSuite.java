package com.nethud.app;

/** NetHUD-03.1 review regressions; decisions/windows are the production components. */
public final class ReviewSuite {
    private static int checks, failures;
    private static final long UNKNOWN = NetSnapshot.RESPONSE_UNKNOWN;
    private static final long LOSS = NetSnapshot.RESPONSE_LOSS;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) failures++;
        System.out.println((ok ? "PASS " : "FAIL ") + name);
    }

    private static final class Feed {
        final MonitoringCore core = new MonitoringCore();
        long now = 100_000L;
        double displayRx, displayTx, qualityRx, qualityTx;
        int quality;
        int tick(long rx, long tx, long dns, long web) {
            now += 500L;
            boolean accepted = core.updateSample(now, rx, tx, false);
            TrafficWindow w = core.window;
            w.addPhysicalSample(now, rx, tx);
            displayRx = w.displayPhysicalRate(w.physicalWindowRate(w.physicalRx, now,
                    TrafficWindow.DISPLAY_RATE_WINDOW_MS, 0), true, true);
            displayTx = w.displayPhysicalRate(w.physicalWindowRate(w.physicalTx, now,
                    TrafficWindow.DISPLAY_RATE_WINDOW_MS, 0), false, true);
            qualityRx = w.physicalWindowRate(w.physicalRx, now,
                    TrafficWindow.QUALITY_RATE_WINDOW_MS, TrafficWindow.QUALITY_RATE_MIN_WINDOW_MS);
            qualityTx = w.physicalWindowRate(w.physicalTx, now,
                    TrafficWindow.QUALITY_RATE_WINDOW_MS, TrafficWindow.QUALITY_RATE_MIN_WINDOW_MS);
            TrafficSnapshot sample = new TrafficSnapshot(displayRx, displayTx,
                    dns, web, true, true, now);
            core.beginDecision(sample);
            return quality = core.finishDecision(sample, qualityRx, qualityTx, accepted);
        }
    }

    private static double working(Feed f, boolean rx) throws Exception {
        java.lang.reflect.Field field = FlowStabilityMonitor.class.getDeclaredField(
                rx ? "workingRxBaseline" : "workingTxBaseline");
        field.setAccessible(true);
        return ((NetworkRateBaseline) field.get(f.core.flowStability)).getWorkingRate();
    }

    private static void constantStream(boolean upload, boolean bothMissing, int gaps) throws Exception {
        String id = "NH-002 " + (upload ? "TX" : "RX") + (bothMissing ? " both unavailable" : " one unavailable") + " gaps=" + gaps;
        Feed f = new Feed();
        long active = 1_000_000_000L, inactive = 10_000L;
        for (int i = 0; i < 80; i++) {
            active += 50_000L;
            f.tick(upload ? inactive : active, upload ? active : inactive, UNKNOWN, UNKNOWN);
        }
        check(id + " initial working rate is 100000", working(f, !upload) == 100_000.0);
        double peakDisplay = 0, peakQuality = 0;
        boolean falseFreeze = false, cleanBaseline = true, freshWindow = true;
        for (int gap = 0; gap < gaps; gap++) {
            active += 50_000L;
            f.tick(bothMissing || !upload ? -1L : inactive,
                    bothMissing || upload ? -1L : inactive, UNKNOWN, UNKNOWN);
            for (int i = 0; i < 44; i++) {
                active += 50_000L;
                f.tick(upload ? inactive : active, upload ? active : inactive, UNKNOWN, UNKNOWN);
                double d = upload ? f.displayTx : f.displayRx;
                double q = upload ? f.qualityTx : f.qualityRx;
                peakDisplay = Math.max(peakDisplay, d);
                if (Double.isFinite(q)) peakQuality = Math.max(peakQuality, q);
                if (i < 8) freshWindow &= Double.isNaN(q);
                falseFreeze |= f.quality == QualityClassifier.FREEZE;
                double level = working(f, !upload);
                cleanBaseline &= Double.isNaN(level) || Math.abs(level - 100_000.0) < .001;
            }
        }
        System.out.println("MEASURE " + id + " display_peak=" + peakDisplay +
                " quality_peak=" + peakQuality + " working=" + working(f, !upload));
        check(id + " no artificial display spike", peakDisplay <= 100_000.0);
        check(id + " no artificial quality-window spike", peakQuality <= 100_000.0);
        check(id + " quality window never crosses missing sample", freshWindow);
        check(id + " invalid data never enters working level", cleanBaseline);
        check(id + " constant stream never FREEZEs after recovery", !falseFreeze);
        check(id + " recovered working rate is 100000", working(f, !upload) == 100_000.0);
        boolean genuineFreeze = false;
        for (int i = 0; i < 44; i++) {
            active += 10_000L; // Real 20 kB/s collapse: direction remains active.
            f.tick(upload ? inactive : active, upload ? active : inactive, UNKNOWN, UNKNOWN);
            genuineFreeze |= f.quality == QualityClassifier.FREEZE;
        }
        check(id + " genuine collapse still detected", genuineFreeze);
        for (int i = 0; i < 60; i++) {
            active += 50_000L;
            f.tick(upload ? inactive : active, upload ? active : inactive, UNKNOWN, UNKNOWN);
        }
        check(id + " genuine collapse recovers", f.quality == QualityClassifier.OK);
    }

    private static void windowGuards() {
        for (long invalid : new long[]{-1L, -7L, Long.MIN_VALUE}) {
            for (boolean rx : new boolean[]{true, false}) {
                TrafficWindow w = new TrafficWindow();
                w.addPhysicalSample(100_000, 1_000_000_000, 1_000_000_000);
                w.addPhysicalSample(100_500, 1_000_050_000, 1_000_050_000);
                w.addPhysicalSample(101_000, rx ? invalid : 1_000_100_000,
                        rx ? 1_000_100_000 : invalid);
                boolean empty = Double.isNaN(w.physicalWindowRate(w.physicalRx, 101_000, 2000, 0)) &&
                        Double.isNaN(w.physicalWindowRate(w.physicalTx, 101_000, 2000, 0));
                w.addPhysicalSample(101_500, 1_000_150_000, 1_000_150_000);
                boolean warm = Double.isNaN(w.physicalWindowRate(w.physicalRx, 101_500, 2000, 0));
                w.addPhysicalSample(102_000, 1_000_200_000, 1_000_200_000);
                check("window rejects negative pair and starts new segment " + invalid + "/" + rx,
                        empty && warm && w.physicalWindowRate(w.physicalRx, 102_000, 2000, 0) == 100_000.0);
            }
        }
        for (int index : new int[]{0, 1}) {
            TrafficWindow w = new TrafficWindow();
            w.addPhysicalSample(100_000, 1_000_000_000, 10_000);
            w.addPhysicalSample(100_500, 1_000_050_000, 10_000);
            w.physicalRx[index] = -1; // Defensive read test, independent of write guard.
            check("window rejects negative delta endpoint " + index,
                    Double.isNaN(w.physicalWindowRate(w.physicalRx, 100_500, 2000, 0)));
        }
    }

    private static Feed normal() {
        Feed f = new Feed();
        for (int i = 0; i < 80; i++) f.tick(1_000_000_000L + i * 50_000L, 10_000, UNKNOWN, UNKNOWN);
        return f;
    }

    private static void historyEdges() {
        Feed raw = normal();
        long callback = raw.now + 500, start = callback - 5000;
        raw.core.recordDnsResult(callback);
        raw.core.recordWebResult(callback, LOSS, start);
        raw.tick(1_004_000_000L, 10_000, 20, UNKNOWN);
        check("history raw WEB LOSS is WARNING despite display UNKNOWN", raw.quality == QualityClassifier.WARNING);
        System.out.println("EDGE raw_WEB_LOSS got=" + raw.core.probeEvidenceSince() + " expected=" + start);
        check("history raw WEB LOSS uses its real attempt start", raw.core.probeEvidenceSince() == start);

        Feed sim = normal();
        callback = sim.now; // NetMonitor SIM publishes callbacks after that tick's decision.
        sim.core.recordWebResult(callback, LOSS, callback - 5000);
        sim.tick(1_004_000_000L, 10_000, UNKNOWN, UNKNOWN);
        check("history callback delivered after preceding decision is new evidence",
                sim.core.probeEvidenceSince() == callback - 5000);

        Feed noStart = normal();
        callback = noStart.now + 500;
        noStart.core.recordWebResult(callback, LOSS);
        noStart.tick(1_004_000_000L, 10_000, UNKNOWN, UNKNOWN);
        check("history WEB failure without start metadata uses callback time",
                noStart.core.probeEvidenceSince() == callback);
        noStart.tick(1_004_050_000L, 10_000, UNKNOWN, UNKNOWN);
        check("history held WEB failure is not a new historical event", noStart.core.probeEvidenceSince() == 0L);

        Feed held = normal();
        callback = held.now + 500;
        held.core.recordWebResult(callback, 200);
        held.tick(1_004_000_000L, 10_000, UNKNOWN, 200);
        callback = held.now + 500;
        held.core.recordDnsResult(callback);
        held.tick(1_004_050_000L, 10_000, LOSS, 200);
        check("history DNS failure without attempt metadata uses observed result time",
                held.core.probeEvidenceSince() == callback);
        callback = held.now + 500;
        held.core.recordDnsResult(callback);
        held.tick(1_004_100_000L, 10_000, 20, 200);
        check("history recovery uses new DNS result, not held WEB latency",
                held.core.probeEvidenceSince() == callback - 20);

        Feed expiry = normal();
        callback = expiry.now + 500;
        expiry.core.recordWebResult(callback, 200);
        expiry.core.recordDnsResult(callback);
        expiry.tick(1_004_000_000L, 10_000, LOSS, 200);
        for (int i = 0; i < 20; i++) expiry.tick(1_004_050_000L + i * 50_000L, 10_000, LOSS, 200);
        check("history expired probes leave active stream OK", expiry.quality == QualityClassifier.OK);
        check("history probe expiry alone never recolors earlier samples", expiry.core.probeEvidenceSince() == 0L);

        Feed staleLoss = normal();
        callback = staleLoss.now + 500;
        staleLoss.core.recordDnsResult(callback);
        staleLoss.tick(1_004_000_000L, 10_000, LOSS, UNKNOWN);
        for (int i = 0; i < 20; i++) staleLoss.tick(1_004_050_000L + i * 50_000L, 10_000, LOSS, UNKNOWN);
        callback = staleLoss.now + 500;
        staleLoss.core.recordWebResult(callback, 100);
        staleLoss.tick(1_005_050_000L, 10_000, LOSS, 100);
        callback = staleLoss.now + 500;
        staleLoss.core.recordWebResult(callback, 6500);
        staleLoss.tick(1_005_100_000L, 10_000, LOSS, 6500);
        check("history fresh slow WEB with stale DNS LOSS uses slow reason",
                staleLoss.core.qualityReason == QualityClassifier.REASON_SLOW);
        check("history stale DNS LOSS cannot choose fresh slow-WEB edge",
                staleLoss.core.probeEvidenceSince() == callback - 6500);

        Feed expiredDns = normal();
        callback = expiredDns.now + 500;
        expiredDns.core.recordDnsResult(callback);
        expiredDns.tick(1_004_000_000L, 10_000, LOSS, UNKNOWN);
        for (int i = 0; i < 19; i++) expiredDns.tick(1_004_050_000L + i * 50_000L, 10_000, LOSS, UNKNOWN);
        callback = expiredDns.now + 500;
        expiredDns.core.recordWebResult(callback, 5000, callback - 5000);
        expiredDns.tick(1_005_000_000L, 10_000, LOSS, 5000);
        check("history unrelated WEB success cannot backdate expired DNS recovery",
                expiredDns.quality == QualityClassifier.OK && expiredDns.core.probeEvidenceSince() == 0L);

        for (boolean webWasFailed : new boolean[]{false, true}) {
            Feed recovery = normal();
            callback = recovery.now + 500;
            recovery.core.recordDnsResult(callback);
            recovery.core.recordWebResult(callback, webWasFailed ? LOSS : 5000);
            recovery.tick(1_004_000_000L, 10_000, LOSS, webWasFailed ? UNKNOWN : 5000);
            callback = recovery.now + 500;
            recovery.core.recordDnsResult(callback);
            recovery.core.recordWebResult(callback, 5000, callback - 5000);
            recovery.tick(1_004_050_000L, 10_000, 20, 5000);
            check("history recovery starts when all prior warning contributors recovered " + webWasFailed,
                    recovery.quality == QualityClassifier.OK && recovery.core.probeEvidenceSince() == callback - 20);
        }

        Feed independent = normal();
        for (int i = 0; i < 40; i++) independent.tick(1_004_000_000L + i * 10_000L, 10_000, UNKNOWN, UNKNOWN);
        check("history independent rate-event fixture reached FREEZE", independent.quality == QualityClassifier.FREEZE);
        check("history rate-only event cannot fabricate probe edge", independent.core.probeEvidenceSince() == 0L);
        callback = independent.now + 500;
        independent.core.recordWebResult(callback, LOSS, callback - 5000);
        independent.tick(1_004_400_000L, 10_000, UNKNOWN, UNKNOWN);
        check("history new probe evidence is retained under independent rate FREEZE",
                independent.quality == QualityClassifier.FREEZE && independent.core.probeEvidenceSince() == callback - 5000);
        callback = independent.now + 500;
        independent.core.recordWebResult(callback, 100, callback - 100);
        independent.tick(1_004_410_000L, 10_000, UNKNOWN, 100);
        check("history probe recovery is retained while total quality remains FREEZE",
                independent.quality == QualityClassifier.FREEZE && independent.core.probeEvidenceSince() == callback - 100);
    }

    private static void historyRepaint() {
        long[] times = {1000, 1500, 2000, 2500};
        int[] quality = {QualityClassifier.OK, QualityClassifier.FREEZE,
                QualityClassifier.WARNING, QualityClassifier.OK};
        int[] nonRate = {QualityClassifier.OK, QualityClassifier.OK,
                QualityClassifier.OK, QualityClassifier.OK};
        boolean[] eligible = {true, true, true, true};
        int[] flow = {NetHistorySnapshot.STABILITY_STABLE, NetHistorySnapshot.STABILITY_FREEZE,
                NetHistorySnapshot.STABILITY_UNSTABLE, NetHistorySnapshot.STABILITY_STABLE};
        QualityTimeline.backfillProbe(times, quality, nonRate, eligible, flow, 0, 4, 1000, QualityClassifier.OK);
        check("history probe recovery cannot erase independent FREEZE", quality[1] == QualityClassifier.FREEZE);
        check("history probe recovery cannot erase independent rate WARNING", quality[2] == QualityClassifier.WARNING);
        QualityTimeline.backfillProbe(times, quality, nonRate, eligible, flow, 0, 4, 1000, QualityClassifier.WARNING);
        check("history probe failure preserves independent FREEZE", quality[1] == QualityClassifier.FREEZE);
        check("history probe repaint updates independent metadata", nonRate[3] == QualityClassifier.WARNING);
        QualityTimeline.backfillRate(times, quality, nonRate, eligible, 0, 4, 1000, FlowStabilityMonitor.NORMAL);
        check("history later rate recovery retains probe WARNING", quality[3] == QualityClassifier.WARNING);
        int[] gaps = {QualityClassifier.OK, QualityClassifier.UNKNOWN, QualityClassifier.OK, QualityClassifier.OK};
        int[] bases = gaps.clone();
        QualityTimeline.backfillProbe(times, gaps, bases, new boolean[]{true, false, true, true},
                flow, 0, 4, 1000, QualityClassifier.WARNING);
        check("history probe repaint stops at no-data gap", gaps[0] == QualityClassifier.OK && gaps[1] == QualityClassifier.UNKNOWN);
        int[] error = {QualityClassifier.OK, QualityClassifier.ERROR, QualityClassifier.OK, QualityClassifier.OK};
        QualityTimeline.backfillProbe(times, error, error.clone(), eligible, flow, 0, 4, 1000, QualityClassifier.WARNING);
        check("history probe repaint preserves confirmed ERROR boundary", error[0] == QualityClassifier.OK && error[1] == QualityClassifier.ERROR);
        int[] wrapped = {QualityClassifier.FREEZE, QualityClassifier.OK, QualityClassifier.OK};
        int[] wrappedBase = {QualityClassifier.OK, QualityClassifier.OK, QualityClassifier.OK};
        QualityTimeline.backfillProbe(new long[]{3000, 3500, 2500}, wrapped, wrappedBase,
                new boolean[]{true, true, true},
                new int[]{NetHistorySnapshot.STABILITY_FREEZE, NetHistorySnapshot.STABILITY_STABLE,
                          NetHistorySnapshot.STABILITY_STABLE}, 2, 3, 3000, QualityClassifier.WARNING);
        check("history probe ring wrap preserves rate and selected time range",
                wrapped[0] == QualityClassifier.FREEZE && wrapped[1] == QualityClassifier.WARNING &&
                wrapped[2] == QualityClassifier.OK && wrappedBase[0] == QualityClassifier.WARNING);
    }

    public static void main(String[] args) throws Exception {
        constantStream(false, false, 1);
        constantStream(true, false, 1);
        constantStream(false, true, 1);
        constantStream(false, false, 4);
        constantStream(true, false, 4);
        windowGuards();
        historyEdges();
        historyRepaint();
        System.out.println(checks + " checks, " + failures + " failures");
        System.exit(failures == 0 ? 0 : 1);
    }
}
