package com.nethud.app;

public final class NetSnapshot {

    public static final long RESPONSE_UNKNOWN = -2L;
    public static final long RESPONSE_LOSS = -1L;

    public static final NetSnapshot EMPTY =
            new NetSnapshot(
                    -1,
                    null,
                    false,
                    null,
                    "",
                    0.0,
                    0.0,
                    RESPONSE_UNKNOWN,
                    -1,
                    -1,
                    RESPONSE_UNKNOWN,
                    RESPONSE_UNKNOWN,
                    RESPONSE_UNKNOWN,
                    RESPONSE_UNKNOWN,
                    QualityClassifier.UNKNOWN,
                    QualityClassifier.REASON_NO_DATA,
                    0L,
                    0L,
                    0,
                    0,
                    0L,
                    false,
                    ChannelStateClassifier.IDLE);

    public final int physicalTransport;
    public final String physicalIface;

    public final boolean vpnOn;
    public final String vpnIface;

    public final String operatorName;

    public final double physicalRxRate;
    public final double physicalTxRate;

    public final long dnsNow;
    public final int dnsTargetIndex;
    public final int dnsSuccessPercent;

    public final long responseNow;
    public final long responseP50;
    public final long responseP95;
    public final long responseJitter;

    public final int quality;
    public final int qualityReason;

    public final long dropEpisodes;
    public final long freezeEpisodes;

    public final int noNetworkEpisodes;

    /*
     * Стабилизированное направление канала:
     * ChannelStateClassifier.IDLE..NO_INTERNET.
     */
    public final int channelState;
    public final int lossEpisodes;

    public final long networkGeneration;
    public final boolean internetOff;

    NetSnapshot(
            int physicalTransport,
            String physicalIface,
            boolean vpnOn,
            String vpnIface,
            String operatorName,
            double physicalRxRate,
            double physicalTxRate,
            long dnsNow,
            int dnsTargetIndex,
            int dnsSuccessPercent,
            long responseNow,
            long responseP50,
            long responseP95,
            long responseJitter,
            int quality,
            int qualityReason,
            long dropEpisodes,
            long freezeEpisodes,
            int noNetworkEpisodes,
            int lossEpisodes,
            long networkGeneration,
            boolean internetOff,
            int channelState) {

        this.physicalTransport = physicalTransport;
        this.physicalIface = physicalIface;

        this.vpnOn = vpnOn;
        this.vpnIface = vpnIface;

        this.operatorName = operatorName;

        this.physicalRxRate = physicalRxRate;
        this.physicalTxRate = physicalTxRate;

        this.dnsNow = dnsNow;
        this.dnsTargetIndex = dnsTargetIndex;
        this.dnsSuccessPercent =
                dnsSuccessPercent;

        this.responseNow = responseNow;
        this.responseP50 = responseP50;
        this.responseP95 = responseP95;
        this.responseJitter = responseJitter;
        this.quality = quality;
        this.qualityReason = qualityReason;

        this.dropEpisodes = dropEpisodes;
        this.freezeEpisodes = freezeEpisodes;

        this.noNetworkEpisodes = noNetworkEpisodes;
        this.lossEpisodes = lossEpisodes;

        this.networkGeneration = networkGeneration;
        this.internetOff = internetOff;
        this.channelState = channelState;
    }
}
