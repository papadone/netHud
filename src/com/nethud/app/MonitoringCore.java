package com.nethud.app;

/**
 * Production decision chain shared by NetMonitor and offline tests.
 * Call order: updateSample -> window -> beginDecision -> finishDecision.
 * Android owns clocks, network callbacks, lifecycle and probe scheduling.
 */
final class MonitoringCore {
    final TrafficWindow window = new TrafficWindow();
    final ChannelStateStabilizer channelStateStabilizer = new ChannelStateStabilizer();
    final ChannelStateHistory channelStateHistory = new ChannelStateHistory();
    final QualityHistory qualityHistory = new QualityHistory();
    final LatencyBaseline dnsBaseline = new LatencyBaseline();
    final LatencyBaseline ttfbBaseline = new LatencyBaseline();
    final FlowStabilityMonitor flowStability = new FlowStabilityMonitor();
    long probeMaxAgeMs = ReachabilityEvidence.ACTIVE_MAX_AGE_MS;
    private long dnsResultAt = -1L;
    private long webResultAt = -1L;
    private boolean webFailed;
    private long decisionDns, decisionWeb;
    private int qualityChannel;
    private long decisionDnsAt, decisionWebStart;
    private boolean dnsPending, webPending, decisionDnsNew, decisionWebNew;
    private long webAttemptStartedAt;
    private int previousNonRateQuality = QualityClassifier.UNKNOWN;
    private boolean dnsWarning, webWarning, previousDnsWarning, previousWebWarning;

    int nonRateQuality = QualityClassifier.UNKNOWN;
    boolean rateEligible;
    int qualityReason = QualityClassifier.REASON_NO_DATA;

    boolean updateSample(long now, long rxBytes, long txBytes, boolean ownProbeMask) {
        boolean accepted = flowStability.updateSample(now, rxBytes, txBytes, ownProbeMask);
        if (accepted) {
            int status = flowStability.getSampleStatus();
            if (status == FlowStabilityMonitor.SAMPLE_COUNTER_RESET ||
                    status == FlowStabilityMonitor.SAMPLE_GAP ||
                    status == FlowStabilityMonitor.SAMPLE_UNSUPPORTED) {
                window.resetPhysicalWindow(true);
            }
        }
        return accepted;
    }

    void recordDnsResult(long now) { dnsResultAt = now; dnsPending = true; }
    void recordWebResult(long now, long latency) {
        recordWebResult(now, latency, -1L);
    }

    void clearWebResult() {
        webResultAt = -1L;
        webFailed = false;
        webPending = false;
        webAttemptStartedAt = 0L;
    }

    void recordWebResult(long now, long latency, long attemptStartedAt) {
        webResultAt = now;
        webFailed = latency == NetSnapshot.RESPONSE_LOSS;
        webPending = true;
        // Use the real attempt if available; a failure alone has no known duration.
        webAttemptStartedAt = attemptStartedAt > 0L && attemptStartedAt <= now
                ? attemptStartedAt : measuredStart(now, latency);
    }

    /** Historical probe edge from this decision's fresh evidence, independent of rate.
     * Expiry, retained values and rate-only transitions are not new probe outcomes. */
    long probeEvidenceSince() {
        if (previousNonRateQuality == nonRateQuality ||
                previousNonRateQuality == QualityClassifier.UNKNOWN ||
                previousNonRateQuality == QualityClassifier.ERROR ||
                nonRateQuality == QualityClassifier.UNKNOWN ||
                nonRateQuality == QualityClassifier.ERROR) {
            return 0L;
        }

        long since = 0L;
        if (nonRateQuality == QualityClassifier.WARNING) {
            if (dnsWarning && decisionDnsNew) {
                since = earlier(since, measuredStart(decisionDnsAt, decisionDns));
            }
            if (webWarning && decisionWebNew) {
                since = earlier(since, decisionWebStart);
            }
        } else if (nonRateQuality == QualityClassifier.OK) {
            // Every previous warning contributor must have measured recovery.
            // Expiry or a healthy unrelated probe cannot prove historical recovery.
            if (previousDnsWarning) {
                if (!decisionDnsNew || decisionDns < 0L) return 0L;
                since = Math.max(since, measuredStart(decisionDnsAt, decisionDns));
            }
            if (previousWebWarning) {
                if (!decisionWebNew || decisionWeb < 0L) return 0L;
                since = Math.max(since, decisionWebStart);
            }
        }
        return since;
    }

    private static long measuredStart(long resultAt, long latency) {
        return latency >= 0L && latency <= resultAt ? resultAt - latency : resultAt;
    }

    private static long earlier(long current, long candidate) {
        if (candidate <= 0L) return current;
        return current == 0L ? candidate : Math.min(current, candidate);
    }

    private long freshProbe(long value, long at, long now) {
        return at >= 0L && now >= at && now - at < probeMaxAgeMs
                ? value : NetSnapshot.RESPONSE_UNKNOWN;
    }

    int beginDecision(TrafficSnapshot sample) {
        decisionDnsNew = dnsPending;
        decisionWebNew = webPending;
        dnsPending = false;
        webPending = false;
        decisionDnsAt = dnsResultAt;
        decisionWebStart = webAttemptStartedAt;
        decisionDns = freshProbe(sample.dnsRtt, dnsResultAt, sample.timestamp);
        // Keep raw endpoint failure evidence separate from display's UNKNOWN TTFB.
        decisionWeb = freshProbe(webFailed ? NetSnapshot.RESPONSE_LOSS : sample.httpsTtfb,
                webResultAt, sample.timestamp);
        int raw = ChannelStateClassifier.classify(
                sample.rxBps, sample.txBps, !sample.networkAvailable,
                decisionDns == NetSnapshot.RESPONSE_LOSS,
                decisionWeb == NetSnapshot.RESPONSE_LOSS);
        int channel = channelStateStabilizer.stabilize(raw, !sample.networkAvailable);
        channelStateHistory.add(channel, sample.timestamp);
        dnsBaseline.observe(decisionDns);
        ttfbBaseline.observe(decisionWeb);
        return channel;
    }

    int finishDecision(TrafficSnapshot sample, double rxQualityRate,
            double txQualityRate, boolean observeFlow) {
        previousNonRateQuality = nonRateQuality;
        previousDnsWarning = dnsWarning;
        previousWebWarning = webWarning;
        int channel = channelStateStabilizer.committedState();
        if (observeFlow) {
            flowStability.observe(sample.timestamp, channel,
                    channelStateStabilizer.candidateState() >= 0,
                    channelStateStabilizer.lastCommitChanged(),
                    rxQualityRate, txQualityRate, !sample.networkAvailable);
        }
        boolean freshTraffic = flowStability.hasFreshSample(sample.timestamp);
        rateEligible = freshTraffic && Double.isFinite(rxQualityRate) && Double.isFinite(txQualityRate);
        qualityChannel = channel == ChannelStateClassifier.NO_INTERNET || freshTraffic
                ? channel : ChannelStateClassifier.IDLE;
        int rateState = rateEligible ? flowStability.getState() : FlowStabilityMonitor.NORMAL;
        nonRateQuality = QualityClassifier.classify(qualityChannel, false, false,
                decisionDns, decisionWeb, dnsBaseline.value(), ttfbBaseline.value());
        dnsWarning = nonRateQuality == QualityClassifier.WARNING &&
                QualityClassifier.classify(ChannelStateClassifier.IDLE, false, false,
                        decisionDns, NetSnapshot.RESPONSE_UNKNOWN, dnsBaseline.value(),
                        ttfbBaseline.value()) == QualityClassifier.WARNING;
        webWarning = nonRateQuality == QualityClassifier.WARNING &&
                QualityClassifier.classify(ChannelStateClassifier.IDLE, false, false,
                        NetSnapshot.RESPONSE_UNKNOWN, decisionWeb, dnsBaseline.value(),
                        ttfbBaseline.value()) == QualityClassifier.WARNING;
        int quality = QualityClassifier.classify(qualityChannel,
                rateState == FlowStabilityMonitor.FREEZE,
                rateState == FlowStabilityMonitor.UNSTABLE,
                decisionDns, decisionWeb, dnsBaseline.value(), ttfbBaseline.value());
        qualityHistory.add(quality, sample.timestamp);
        qualityReason = QualityClassifier.explain(qualityChannel,
                rateState == FlowStabilityMonitor.FREEZE,
                rateState == FlowStabilityMonitor.UNSTABLE,
                decisionDns, decisionWeb, dnsBaseline.value(), ttfbBaseline.value());
        return quality;
    }

    static long aggregateWebLatency(boolean physicalOffline, long latency) {
        if (physicalOffline) return NetSnapshot.RESPONSE_LOSS;
        return latency >= 0L ? latency : NetSnapshot.RESPONSE_UNKNOWN;
    }
}
