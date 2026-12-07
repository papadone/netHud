package com.nethud.app;

/** Tests execute the production core; there is no replay decision algorithm here. */
public final class CoreSuite {
    private static int checks, failures;
    private static final long UNKNOWN = NetSnapshot.RESPONSE_UNKNOWN;
    private static final long LOSS = NetSnapshot.RESPONSE_LOSS;
    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) failures++;
        System.out.println((ok ? "PASS " : "FAIL ") + name);
    }

    /** Sensor fixture: cumulative bytes and already delivered probe results. */
    private static final class Feed {
        final MonitoringCore core = new MonitoringCore();
        long now = 100_000L, rx, tx;
        int quality;
        int channel;
        double qrx, qtx;
        boolean available = true;
        int tick(long dt, long rxBytes, long txBytes, long dns, long web, boolean masked) {
            now += dt; rx = rxBytes; tx = txBytes;
            boolean accepted = core.updateSample(now, rx, tx, masked);
            TrafficWindow w = core.window;
            w.addPhysicalSample(now, rx, tx);
            double drx = w.displayPhysicalRate(w.physicalWindowRate(w.physicalRx, now, TrafficWindow.DISPLAY_RATE_WINDOW_MS, 0), true, available);
            double dtx = w.displayPhysicalRate(w.physicalWindowRate(w.physicalTx, now, TrafficWindow.DISPLAY_RATE_WINDOW_MS, 0), false, available);
            qrx = w.physicalWindowRate(w.physicalRx, now, TrafficWindow.QUALITY_RATE_WINDOW_MS, TrafficWindow.QUALITY_RATE_MIN_WINDOW_MS);
            qtx = w.physicalWindowRate(w.physicalTx, now, TrafficWindow.QUALITY_RATE_WINDOW_MS, TrafficWindow.QUALITY_RATE_MIN_WINDOW_MS);
            TrafficSnapshot sample = new TrafficSnapshot(drx,dtx,dns,web,available,true,now);
            channel = core.beginDecision(sample);
            quality = core.finishDecision(sample,qrx,qtx,accepted);
            return quality;
        }
        int rate(double r, long dns, long web) {
            if (dns != UNKNOWN) core.recordDnsResult(now+500);
            if (web != UNKNOWN) core.recordWebResult(now+500,web);
            return tick(500,rx+Math.round(r*.5),tx,dns,web,false);
        }
        void warm() { for (int i=0;i<80;i++) rate(6_000_000,UNKNOWN,UNKNOWN); }
        void freeze() { warm(); for (int i=0;i<30;i++) rate(300_000,UNKNOWN,UNKNOWN); }
    }

    private static void windowsAndDecisions() {
        Feed f = new Feed();
        f.rate(6_000_000,UNKNOWN,UNKNOWN);
        check("cold quality window is NaN", Double.isNaN(f.qrx));
        f.warm();
        check("counter window reaches exact working rate",f.qrx == 6_000_000);
        check("normal active traffic is OK",f.quality == QualityClassifier.OK);
        check("WEB failed endpoint remains UNKNOWN in display",MonitoringCore.aggregateWebLatency(false,LOSS)==UNKNOWN);
        check("offline WEB remains LOSS",MonitoringCore.aggregateWebLatency(true,10)==LOSS);
        check("successful WEB preserved",MonitoringCore.aggregateWebLatency(false,123)==123);
        Feed drop = new Feed(); drop.freeze();
        check("true active-flow collapse reaches FREEZE",drop.quality == QualityClassifier.FREEZE);
        for (int i=0;i<40;i++) drop.rate(6_000_000,UNKNOWN,UNKNOWN);
        check("true collapse recovers to OK",drop.quality == QualityClassifier.OK);
        check("recovery reason agrees",drop.core.qualityReason == QualityClassifier.REASON_NONE);
        check("quality history latest agrees",drop.core.qualityHistory.verdictAt(drop.core.qualityHistory.size()-1)==drop.quality);
    }

    private static void invalidMeasurements() {
        for (int status : new int[]{FlowStabilityMonitor.SAMPLE_UNSUPPORTED,
                FlowStabilityMonitor.SAMPLE_GAP,FlowStabilityMonitor.SAMPLE_COUNTER_RESET}) {
            Feed f = new Feed(); f.freeze();
            check("NH-002 precondition FREEZE "+status,f.quality==QualityClassifier.FREEZE);
            if (status==FlowStabilityMonitor.SAMPLE_UNSUPPORTED) f.tick(500,-1,-1,UNKNOWN,UNKNOWN,false);
            else if (status==FlowStabilityMonitor.SAMPLE_GAP) f.tick(2500,f.rx+100,f.tx,UNKNOWN,UNKNOWN,false);
            else f.tick(500,0,0,UNKNOWN,UNKNOWN,false);
            check("NH-002 invalid status "+status,f.core.flowStability.getSampleStatus()==status);
            check("NH-002 invalid measurements yield UNKNOWN "+status,f.quality==QualityClassifier.UNKNOWN);
            check("NH-002 invalid measurements clear evidence "+status,!f.core.flowStability.hasCurrentRateEvidence());
            check("NH-002 reason is no data "+status,f.core.qualityReason==QualityClassifier.REASON_NO_DATA);
            check("NH-002 history agrees "+status,f.core.qualityHistory.verdictAt(f.core.qualityHistory.size()-1)==QualityClassifier.UNKNOWN);
            // Return to positive counters after unsupported; do not generate an accidental reset.
            if (f.rx<0) {f.rx=0;f.tx=0;}
            for(int i=0;i<3;i++) f.rate(300_000,UNKNOWN,UNKNOWN);
            check("NH-002 warmup cannot restore stale FREEZE "+status,f.quality!=QualityClassifier.FREEZE);
            for(int i=0;i<100;i++) f.rate(6_000_000,UNKNOWN,UNKNOWN);
            check("NH-002 valid data recovers "+status,f.quality==QualityClassifier.OK);
            for(int i=0;i<30;i++) f.rate(300_000,UNKNOWN,UNKNOWN);
            check("NH-002 new genuine collapse still detected "+status,f.quality==QualityClassifier.FREEZE);
        }
        Feed missing = new Feed(); missing.freeze();
        for(int i=0;i<24;i++) missing.tick(500,-1,-1,UNKNOWN,UNKNOWN,false);
        check("NH-002 ten seconds unsupported cannot hold FREEZE",missing.quality==QualityClassifier.UNKNOWN);
        Feed ambiguous=new Feed(); ambiguous.freeze();
        ambiguous.tick(500,ambiguous.rx+1000,ambiguous.tx,UNKNOWN,UNKNOWN,true);
        check("NH-002 own-probe ambiguity has no current FREEZE",ambiguous.quality!=QualityClassifier.FREEZE);
    }

    private static void probesAndIdle() {
        Feed f = new Feed(); f.warm(); f.rate(6_000_000,LOSS,LOSS);
        check("NH-004 two failed probes with live stream -> WARNING",f.quality==QualityClassifier.WARNING);
        check("NH-004 reason identifies both probes",f.core.qualityReason==QualityClassifier.REASON_PROBES_LOST);
        check("NH-004 history records WARNING",f.core.qualityHistory.verdictAt(f.core.qualityHistory.size()-1)==QualityClassifier.WARNING);
        Feed idle = new Feed();
        for(int i=0;i<80;i++) idle.rate(0,UNKNOWN,UNKNOWN);
        check("no demand is UNKNOWN without probes",idle.quality==QualityClassifier.UNKNOWN);
        for(int i=0;i<12;i++) idle.rate(0,LOSS,LOSS);
        check("NH-004 idle probe failures without quorum -> WARNING",idle.quality==QualityClassifier.WARNING);
        Feed stop = new Feed(); stop.warm();
        boolean freeze=false;
        for(int i=0;i<100;i++) freeze |= stop.rate(0,20,200)==QualityClassifier.FREEZE;
        check("absence of traffic demand never creates FREEZE",!freeze);
        check("idle with healthy probes is OK",stop.quality==QualityClassifier.OK);
    }

    private static void expiredMeasurements() {
        Feed f=new Feed(); f.freeze(); f.rate(300_000,20,200);
        for(int i=0;i<24;i++) f.tick(500,-1,-1,20,200,false);
        check("NH-002 old successful probes plus missing traffic -> UNKNOWN",f.quality==QualityClassifier.UNKNOWN);
    }

    private static void graphBackfill() {
        long[] times={1000,1500,2000,2500,3000};
        int[] base={QualityClassifier.WARNING,QualityClassifier.ERROR,
                QualityClassifier.UNKNOWN,QualityClassifier.OK,QualityClassifier.WARNING};
        int[] graph=base.clone();
        boolean[] eligible={true,true,false,true,true};
        QualityTimeline.backfillRate(times,graph,base,eligible,0,5,1000,FlowStabilityMonitor.NORMAL);
        check("NH-004 graph recovery preserves probe WARNING",graph[0]==QualityClassifier.WARNING);
        check("NH-004 graph recovery preserves ERROR",graph[1]==QualityClassifier.ERROR);
        check("NH-002 graph cannot backfill through data gap",graph[2]==QualityClassifier.UNKNOWN);
        check("NH-004 latest graph reason and verdict agree",graph[4]==QualityClassifier.WARNING);
        QualityTimeline.backfillRate(times,graph,base,eligible,0,5,1000,FlowStabilityMonitor.FREEZE);
        check("NH-004 graph FREEZE preserves confirmed ERROR",graph[1]==QualityClassifier.ERROR);
        check("NH-002 graph FREEZE preserves data gap",graph[2]==QualityClassifier.UNKNOWN);
        check("true flow collapse backfills eligible graph",graph[3]==QualityClassifier.FREEZE);
    }

    private static void boundaries() {
        Feed f=new Feed(); f.freeze();
        int before=f.quality;
        f.tick(249,f.rx,f.tx,UNKNOWN,UNKNOWN,false);
        check("too frequent sample is ignored",!f.core.flowStability.isSampleAccepted());
        check("ignored sample preserves fresh decision",f.quality==before);
        Feed edge=new Feed(); edge.warm();
        edge.tick(2000,edge.rx+12_000_000,edge.tx,UNKNOWN,UNKNOWN,false);
        check("existing 2000ms boundary remains valid",edge.core.flowStability.getSampleStatus()==FlowStabilityMonitor.SAMPLE_VALID);
        edge.tick(2001,edge.rx+12_000_000,edge.tx,UNKNOWN,UNKNOWN,false);
        check("2001ms is GAP",edge.quality==QualityClassifier.UNKNOWN);
        Feed partial=new Feed(); partial.freeze();
        partial.tick(500,-1,partial.tx,UNKNOWN,UNKNOWN,false);
        check("one unsupported direction invalidates measurements",partial.quality==QualityClassifier.UNKNOWN);
        Feed probe=new Feed(); probe.warm();
        probe.core.recordWebResult(probe.now+500,LOSS);
        probe.rate(6_000_000,20,UNKNOWN);
        check("raw WEB failure remains WARNING with normalized UNKNOWN",probe.quality==QualityClassifier.WARNING);
        check("single WEB failure has single-probe reason",probe.core.qualityReason==QualityClassifier.REASON_PROBE_LOST);
        probe.core.recordWebResult(probe.now,100);
        probe.tick(9999,-1,-1,UNKNOWN,100,false);
        check("probe evidence is fresh before existing 10s expiry",probe.quality==QualityClassifier.OK);
        probe.tick(1,-1,-1,UNKNOWN,100,false);
        check("probe evidence expires at existing 10s boundary",probe.quality==QualityClassifier.UNKNOWN);
        Feed error=new Feed(); error.freeze(); error.available=false;
        error.tick(500,error.rx,error.tx,UNKNOWN,UNKNOWN,false);
        check("confirmed offline takes precedence over rate FREEZE",error.quality==QualityClassifier.ERROR);
        check("offline reason is NO_NET",error.core.qualityReason==QualityClassifier.REASON_NO_NET);
        Feed noResult=new Feed(); noResult.warm();
        noResult.core.recordWebResult(noResult.now+500,UNKNOWN);
        noResult.rate(6_000_000,UNKNOWN,UNKNOWN);
        check("UNKNOWN WEB outcome is missing data, not a failed probe",noResult.quality==QualityClassifier.OK);
        noResult.core.recordWebResult(noResult.now,LOSS);
        noResult.core.clearWebResult();
        noResult.rate(6_000_000,UNKNOWN,UNKNOWN);
        check("path reset clears raw WEB failure evidence",noResult.quality==QualityClassifier.OK);
        int[] values={QualityClassifier.OK,QualityClassifier.WARNING,QualityClassifier.UNKNOWN,QualityClassifier.ERROR};
        boolean combine=true;
        for(int base:values) {
            combine &= QualityTimeline.combine(FlowStabilityMonitor.NORMAL,base)==base;
            combine &= QualityTimeline.combine(FlowStabilityMonitor.FREEZE,base)==
                    (base==QualityClassifier.ERROR?base:QualityClassifier.FREEZE);
        }
        check("graph composition preserves probe verdict and ERROR priority",combine);
        int[] q={QualityClassifier.ERROR,QualityClassifier.WARNING,QualityClassifier.OK};
        QualityTimeline.backfillRate(new long[]{3000,3500,2500},q,q.clone(),new boolean[]{true,true,true},2,3,3000,FlowStabilityMonitor.FREEZE);
        check("circular graph preserves ERROR and fills selected range",q[0]==QualityClassifier.ERROR && q[1]==QualityClassifier.FREEZE && q[2]==QualityClassifier.OK);
    }

    private static void reachability() {
        ReachabilityEvidence e=new ReachabilityEvidence();
        long now=200_000;
        e.recordSystem(now,true,true);
        for(int i=0;i<ResponseProbe.targetCount();i++) e.recordWeb(now,i,ReachabilityEvidence.OUTCOME_ERROR);
        check("failed endpoints with active stream are DEGRADED",
                ReachabilityClassifier.classify(e,now,ReachabilityEvidence.ACTIVE_MAX_AGE_MS,true,true)==ReachabilityClassifier.DEGRADED);
        check("all WEB targets fail without stream: confirmed DEAD",
                ReachabilityClassifier.classify(e,now,ReachabilityEvidence.ACTIVE_MAX_AGE_MS,false,true)==ReachabilityClassifier.DEAD);
        check("expired endpoint failures become UNKNOWN",
                ReachabilityClassifier.classify(e,now+ReachabilityEvidence.ACTIVE_MAX_AGE_MS,ReachabilityEvidence.ACTIVE_MAX_AGE_MS,false,true)==ReachabilityClassifier.UNKNOWN);
    }

    /** Source-driven smoke/regression of the shared decisions, not Android execution.
     * Callbacks are delivered AFTER decisions as in NetMonitor's SIM path. */
    private static void scenarios() {
        String[] names=SimulationController.scenarioNames();
        for(int idx=0;idx<names.length;idx++) {
            SimulationSource source=new SimulationSource();
            Feed f=new Feed();
            source.reset(f.now);
            long dns=UNKNOWN,web=UNKNOWN;
            String iface=null;
            boolean first=true,consistent=true,validFreeze=true;
            int[] counts=new int[5];
            for(int i=0;i<240;i++) {
                SimulationSource.Frame frame=source.frame(f.now+500,idx,true);
                f.available=frame.physicalTransport>=0;
                if(first || !java.util.Objects.equals(iface,frame.physicalIface)) {
                    f.core.window.resetPhysicalWindow(false);
                    f.core.flowStability.reset();
                    f.core.dnsBaseline.reset(); f.core.ttfbBaseline.reset();
                    dns=UNKNOWN; web=UNKNOWN; iface=frame.physicalIface; first=false;
                }
                f.tick(500,frame.rxBytes,frame.txBytes,dns,web,false);
                counts[f.quality]++;
                consistent &= f.core.qualityHistory.verdictAt(f.core.qualityHistory.size()-1)==f.quality;
                validFreeze &= f.quality!=QualityClassifier.FREEZE ||
                        (f.core.rateEligible && f.core.flowStability.hasCurrentRateEvidence() &&
                         f.core.flowStability.getState()==FlowStabilityMonitor.FREEZE &&
                         f.core.qualityReason==QualityClassifier.REASON_RATE_FREEZE);
                if(frame.webDue && f.available) {
                    web=MonitoringCore.aggregateWebLatency(false,frame.webLatency);
                    f.core.recordWebResult(f.now,frame.webLatency);
                }
                if(frame.dnsDue && f.available) {
                    dns=frame.dnsLatency; f.core.recordDnsResult(f.now);
                }
            }
            check(names[idx]+" shared-core history agrees",consistent);
            check(names[idx]+" FREEZE always has current flow evidence",validFreeze);
            // Stress is still injecting at t=120s. Explicit quiet input verifies recovery.
            if (SimulationController.isStress(idx)) {
                f.available=true;
                for(int quiet=0;quiet<60;quiet++) f.rate(6_000_000,20,200);
            }
            check(names[idx]+" finishes recovered"+
                    (SimulationController.isStress(idx)?" after explicit quiet tail":""),
                    f.quality==QualityClassifier.OK);
            System.out.println("SCENARIO "+names[idx]+" OK/WARNING/FREEZE/ERROR/UNKNOWN="+java.util.Arrays.toString(counts));
        }
    }

    public static void main(String[] args) {
        windowsAndDecisions(); invalidMeasurements(); probesAndIdle(); graphBackfill(); expiredMeasurements(); boundaries(); reachability(); scenarios();
        System.out.println(checks+" checks, "+failures+" failures");
        System.exit(failures==0?0:1);
    }
}
