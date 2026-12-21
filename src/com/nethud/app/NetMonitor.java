package com.nethud.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

public final class NetMonitor
        extends ConnectivityManager.NetworkCallback
        implements Runnable,
        NetworkDirtyListener,
        ScreenStateListener {

    private static NetMonitor instance;
    private static int users;
    private static Runnable stateListener;

    static void listen(Runnable callback) { stateListener = callback; }
    static void unlisten(Runnable callback) {
        if (stateListener == callback) stateListener = null;
    }

    static boolean isMeasuring() {
        return instance != null && instance.running && instance.activeWork;
    }

    private static void publishState() {
        if (stateListener != null) stateListener.run();
    }

    static synchronized void stopNow() {
        NetMonitor previous = instance;
        instance = null; // invalidate all leases, including late releases from an old service
        users = 0;
        if (previous != null) {
            previous.stop();
            previous.handler.removeCallbacksAndMessages(null);
        }
    }

    private static final long RETENTION_MS = 60_000L;

    private static final int OBSERVER_ACTIVE = 0;
    private static final int OBSERVER_RETENTION = 1;
    private static final int OBSERVER_DORMANT = 2;

    public static synchronized NetMonitor acquire(Context context) {
        if (instance == null) {
            instance = new NetMonitor(
                    context.getApplicationContext());
        }

        users++;

        if (users == 1) {
            if (instance.running) {
                instance.onDemandActive();
            } else {
                instance.start();
            }
        }

        return instance;
    }

    public static synchronized void notifySettingsChanged() {
        if (instance != null) {
            instance.onSettingsChanged();
        }
    }

    public static synchronized void beginForegroundLoadWindow() {
        if (instance != null) {
            instance.beginForegroundLoad();
        }
    }

    public static synchronized void endForegroundLoadWindow() {
        if (instance != null) {
            instance.endForegroundLoad();
        }
    }

    public static synchronized void beginBackgroundLoadWindow() {
        if (instance != null) {
            instance.beginBackgroundLoad();
        }
    }

    public static synchronized void endBackgroundLoadWindow() {
        if (instance != null) {
            instance.endBackgroundLoad();
        }
    }

    public void release() {
        synchronized (NetMonitor.class) {
            if (instance != this || users <= 0) {
                return;
            }

            users--;

            if (users == 0) {
                onNoUsers();
            }
        }
    }

    private final Context context;
    private final ConnectivityManager connectivityManager;
    private final TelephonyManager telephonyManager;
    private final Handler handler;
    private final WebProbeRunner webProbeRunner;
    private final DnsProbeRunner dnsProbeRunner;
    private final NetworkWatcher networkWatcher;
// #if DEVELOPMENT
    private final SimulationSource simulationSource =
            new SimulationSource();
// #endif
    private final PowerManager powerManager;
    private final ScreenStateReceiver screenReceiver;

    private boolean screenReceiverRegistered;
    private boolean activeWork;
    private boolean screenInteractive = true;

    private int observerState =
            OBSERVER_DORMANT;

    private final Runnable retentionTimeout =
            this::finishRetention;

    private final ArrayList<Network> candidateNetworks =
            new ArrayList<>();


    private volatile boolean running;
    private volatile boolean networkDirty = true;

// #if DEVELOPMENT
    private boolean simulationEnabled;
    private long simulationRevision;
// #endif

    private static final long[] NETWORK_RETRY_DELAYS_MS = {
            500L,
            1_000L,
            2_000L,
            5_000L
    };

    private volatile long nextNetworkRetryAt;
    private volatile int networkRetryStep;

    private volatile NetSnapshot snapshot = NetSnapshot.EMPTY;

    private final MonitoringCore core = new MonitoringCore();

    private final ChannelStateHistory channelStateHistory =
            core.channelStateHistory;

    private final ChannelStateStabilizer channelStateStabilizer =
            core.channelStateStabilizer;

    private final QualityHistory qualityHistory =
            core.qualityHistory;

    private final LatencyBaseline dnsBaseline =
            core.dnsBaseline;

    private final LatencyBaseline ttfbBaseline =
            core.ttfbBaseline;

    private int currentQuality =
            QualityClassifier.UNKNOWN;

    /*
     * Display-обнуление при «инета нет»:
     * скорость в мир равна нулю, что бы ни гонял
     * стек до провайдера.
     */
    private boolean displayInternetOff;


    private static final int LOAD_FOREGROUND = 0;
    private static final int LOAD_BACKGROUND = 1;
    private static final int LOAD_WINDOW_COUNT = 2;

    private final boolean[] loadActive =
            new boolean[LOAD_WINDOW_COUNT];

    private final long[] loadStart =
            new long[LOAD_WINDOW_COUNT];

    private final long[] loadCpuStart =
            new long[LOAD_WINDOW_COUNT];

    private final long[] loadCycles =
            new long[LOAD_WINDOW_COUNT];

    private final long[] loadPings =
            new long[LOAD_WINDOW_COUNT];

    /*
     * Секундное кольцо загрузки для графика шторки:
     * весь SoC и самое горячее ядро, в процентах.
     */
    private static final int CPU_RING = 64;

    private final long[] cpuRingTimes =
            new long[CPU_RING];

    private final float[] cpuRingSoc =
            new float[CPU_RING];

    private final float[] cpuRingCore =
            new float[CPU_RING];

    /*
     * 0 = экран, шторка закрыта; 1 = шторка открыта;
     * 2 = приложение в фоне.
     */
    private final byte[] cpuRingState =
            new byte[CPU_RING];

    private volatile boolean sheetOpenForPerf;

    private int cpuRingPos;
    private int cpuRingCount;
    private long lastCpuRingSample;

    private java.util.Map<Integer, long[]>
            lastCpuRingSnapshot;


    @SuppressWarnings("unchecked")
    private final java.util.Map<Integer, Long>[]
            loadThreadBaseline =
                    new java.util.Map[2];

    private final NetLoadSnapshot[] loadSnapshots = {
            NetLoadSnapshot.EMPTY,
            NetLoadSnapshot.EMPTY
    };

    private String currentPhysicalIface;
    private String currentVpnIface;
    private int currentPhysicalTransport = -1;
    private boolean currentVpnOn;
    private String currentOperatorName = "";

    private long currentActiveNetworkHandle;
    private boolean currentValidated;

    private volatile long networkGeneration;

    private static final long PING_ACTIVE_INTERVAL_MS = 1_000;
    private static final long PING_IDLE_INTERVAL_MS = 4_000;

    /*
     * DNS пока отдельный фоновый сенсор.
     * Не влияет на WEB-график или классификацию.
     *
     * Интервалы имеют случайный разброс:
     * точного сетевого heartbeat не создаём.
     */
    private static final long DNS_ACTIVE_INTERVAL_MIN_MS = 3_000;
    private static final long DNS_ACTIVE_INTERVAL_MAX_MS = 5_000;
    private static final long DNS_IDLE_INTERVAL_MIN_MS = 7_000;
    private static final long DNS_IDLE_INTERVAL_MAX_MS = 10_000;

    private static final long ACTIVE_TRAFFIC_HOLD_MS = 5_000;
    private static final long OWN_PROBE_TAIL_MS = 750L;

    private static final long DISPLAY_RATE_WINDOW_MS = TrafficWindow.DISPLAY_RATE_WINDOW_MS;
    private static final long QUALITY_RATE_WINDOW_MS = TrafficWindow.QUALITY_RATE_WINDOW_MS;
    private static final long QUALITY_RATE_MIN_WINDOW_MS = TrafficWindow.QUALITY_RATE_MIN_WINDOW_MS;

    private long lastPingLaunch;

    /*
     * Начало текущей WEB-попытки.
     * GREY после quorum должен backfill-иться
     * от начала первой failed-пробы, а не от timeout callback.
     */
    private long currentWebAttemptStartedAt;

    private long nextDnsLaunchAt;
    private int lastDnsTargetIndex = -1;
    private long dnsNow = NetSnapshot.RESPONSE_UNKNOWN;
    private int dnsResultTargetIndex = -1;

    private final DnsTelemetry dnsTelemetry =
            new DnsTelemetry();

    private int pingTargetIndex;

    private boolean probeNoResponse;
    private int probeRecoverySuccesses;

    /*
     * Начало подтверждаемой серии восстановления WEB.
     * После третьего последовательного success GREY
     * backfill-ится в BLUE от первого success серии.
     */
    private long probeRecoveryCandidateSince;

    /*
     * Неподтверждённый WEB no-response quorum.
     * Одна failed-цель сама по себе GREY не создаёт.
     */
    private int webNoResponseFailedMask;
    private long webNoResponseCandidateSince;

    private boolean networkRecoveryPending;

    private volatile int currentReachability =
            ReachabilityClassifier.UNKNOWN;

    private final FlowStabilityMonitor flowStability =
            core.flowStability;

    private final ReachabilityEvidence reachabilityEvidence =
            new ReachabilityEvidence();

    private long trafficActiveUntil;
    private long ownProbeMaskUntil;


    private String lastPhysicalIface = "";

    private final long[] physicalRx = core.window.physicalRx;
    private final long[] physicalTx = core.window.physicalTx;

    private static final long PING_STATS_WINDOW_MS = 60_000;
    private static final int PING_HISTORY_SIZE = 64;

    private final long[] latencyTimes =
            new long[PING_HISTORY_SIZE];
    private final long[] latencyValues =
            new long[PING_HISTORY_SIZE];
    private final boolean[] latencyProbeOk =
            new boolean[PING_HISTORY_SIZE];

    private final long[] latencySuccessful =
            new long[PING_HISTORY_SIZE];

    private static final long GRAPH_SAMPLE_MS = 500;
    private static final int GRAPH_HISTORY_SIZE = 128;

    private final long[] graphTimes =
            new long[GRAPH_HISTORY_SIZE];
    private final double[] graphRx =
            new double[GRAPH_HISTORY_SIZE];
    private final double[] graphTx =
            new double[GRAPH_HISTORY_SIZE];
    private final long[] graphPing =
            new long[GRAPH_HISTORY_SIZE];

    /*
     * graphPing хранит display-Y каждого общего 500-мс slot.
     * graphPingMeasured отличает реальную WEB-пробу
     * от HOLD последнего успешного TTFB.
     */
    private final boolean[] graphPingMeasured =
            new boolean[GRAPH_HISTORY_SIZE];

    /*
     * Failed WEB outcome в общем 500-мс slot.
     * Это не TTFB-измерение, поэтому хранится отдельно.
     */
    private final boolean[] graphPingFailed =
            new boolean[GRAPH_HISTORY_SIZE];

    /*
     * graphStability хранит только состояние RX/TX-потока.
     * graphProbeState хранит только состояние WEB-проб.
     */
    private final int[] graphStability =
            new int[GRAPH_HISTORY_SIZE];

    private final int[] graphProbeState =
            new int[GRAPH_HISTORY_SIZE];

    private final int[] graphStabilityAlpha =
            new int[GRAPH_HISTORY_SIZE];

    private final boolean[] graphNoResponse =
            new boolean[GRAPH_HISTORY_SIZE];

    /*
     * Пока UI читает один снимок,
     * следующий getGraphHistory()
     * заполняет второй.
     */
    private final int[] graphNonRateQuality = new int[GRAPH_HISTORY_SIZE];
    private final boolean[] graphRateEligible = new boolean[GRAPH_HISTORY_SIZE];

    private final int[] graphQuality =
            new int[GRAPH_HISTORY_SIZE];

    private final NetHistorySnapshot[] graphSnapshots = {
            new NetHistorySnapshot(GRAPH_HISTORY_SIZE),
            new NetHistorySnapshot(GRAPH_HISTORY_SIZE)
    };

    private int graphSnapshotIndex;

    private int graphPos;
    private int graphCount;
    private long lastGraphSample;

    private boolean graphPingPending;
    private boolean graphWebFailPending;
    private long graphPendingPing =
            NetSnapshot.RESPONSE_UNKNOWN;

    private long graphHoldPing =
            NetSnapshot.RESPONSE_UNKNOWN;
    private long graphHoldPingAt;

    private boolean graphPingBreakPending;
    private boolean graphNoInternetTransitionPending;

    private int latencyPos;
    private int latencyCount;

    private long responseNow = NetSnapshot.RESPONSE_UNKNOWN;
    private long responseP50 = NetSnapshot.RESPONSE_UNKNOWN;
    private long responseP95 = NetSnapshot.RESPONSE_UNKNOWN;
    private long responseJitter = NetSnapshot.RESPONSE_UNKNOWN;

    private int currentQualityReason =
            QualityClassifier.REASON_NONE;
    private long responseReferenceP50 = NetSnapshot.RESPONSE_UNKNOWN;
    private long lastWebResultAt;
    private int responseSuccessCount;
    private long dropEpisodes = -2;
    private long freezeEpisodes = -2;
    private int noNetworkEpisodes;
    private int lossEpisodes;


    private NetMonitor(Context context) {
        this.context = context;

        connectivityManager =
                (ConnectivityManager)
                        context.getSystemService(
                                Context.CONNECTIVITY_SERVICE);

        telephonyManager =
                (TelephonyManager)
                        context.getSystemService(
                                Context.TELEPHONY_SERVICE);

        handler = new Handler(Looper.getMainLooper());

        webProbeRunner =
                new WebProbeRunner(
                        handler,
                        this::consumeWebProbeResult);

        dnsProbeRunner =
                new DnsProbeRunner(
                        handler,
                        this::consumeDnsProbeResult);

        networkWatcher = new NetworkWatcher(this);

        powerManager =
                (PowerManager)
                        context.getSystemService(
                                Context.POWER_SERVICE);

        screenReceiver =
                new ScreenStateReceiver(this);
    }

    public NetSnapshot getSnapshot() {
        return snapshot;
    }

    public NetLoadSnapshot getForegroundLoadSnapshot() {
        return getLoadSnapshot(LOAD_FOREGROUND);
    }

    public NetLoadSnapshot getBackgroundLoadSnapshot() {
        return getLoadSnapshot(LOAD_BACKGROUND);
    }

    private final NetLoadSnapshot[] loadSnapshotCache =
            new NetLoadSnapshot[2];

    private final long[] loadSnapshotCacheAt =
            new long[2];

    private NetLoadSnapshot getLoadSnapshot(
            int window) {

        if (loadActive[window]) {
            long now =
                    android.os.SystemClock
                            .elapsedRealtime();

            /*
             * Пересборка активного окна включает
             * проход сэмплера по /proc — не чаще
             * раза в секунду, иначе измеритель
             * кормит сам себя.
             */
            if (loadSnapshotCache[window] != null &&
                now - loadSnapshotCacheAt[window] <
                        1_000L) {

                return loadSnapshotCache[window];
            }

            NetLoadSnapshot fresh =
                    makeLoadSnapshot(
                            loadStart[window],
                            loadCpuStart[window],
                            loadCycles[window],
                            loadPings[window],
                            loadThreadBaseline[window]);

            loadSnapshotCache[window] = fresh;
            loadSnapshotCacheAt[window] = now;

            return fresh;
        }

        loadSnapshotCache[window] = null;

        return loadSnapshots[window];
    }

    private void sampleCpuRing(long now) {
        if (now - lastCpuRingSample < 1_000L) {
            return;
        }

        java.util.Map<Integer, long[]> snapshot =
                ThreadCpuSampler.fullSnapshot();

        if (lastCpuRingSnapshot != null &&
            lastCpuRingSample > 0L) {

            long dt = now - lastCpuRingSample;

            int cores =
                    Math.max(
                            1,
                            Runtime.getRuntime()
                                    .availableProcessors());

            long[] delta =
                    ThreadCpuSampler.deltaSummary(
                            lastCpuRingSnapshot,
                            snapshot,
                            cores);

            float socPct =
                    100f * delta[0] /
                    (float) (dt * cores);

            float corePct =
                    100f * delta[1] / (float) dt;

            cpuRingTimes[cpuRingPos] = now;
            cpuRingSoc[cpuRingPos] = socPct;
            cpuRingCore[cpuRingPos] = corePct;
            cpuRingState[cpuRingPos] =
                    loadActive[LOAD_FOREGROUND]
                            ? (sheetOpenForPerf
                                    ? (byte) 1
                                    : (byte) 0)
                            : (byte) 2;

            cpuRingPos =
                    (cpuRingPos + 1) % CPU_RING;

            if (cpuRingCount < CPU_RING) {
                cpuRingCount++;
            }
        }

        lastCpuRingSnapshot = snapshot;
        lastCpuRingSample = now;
    }

    /*
     * Копия кольца в хронологическом порядке:
     * [times, soc, core] в выходные массивы,
     * возвращает число точек.
     */
    public void setSheetOpenForPerf(boolean open) {
        sheetOpenForPerf = open;
    }

    public synchronized int copyCpuRing(
            long[] outTimes,
            float[] outSoc,
            float[] outCore,
            byte[] outState) {

        int n =
                Math.min(
                        cpuRingCount,
                        outTimes.length);

        int start =
                (cpuRingPos - n + CPU_RING)
                        % CPU_RING;

        for (int i = 0; i < n; i++) {
            int index =
                    (start + i) % CPU_RING;

            outTimes[i] = cpuRingTimes[index];
            outSoc[i] = cpuRingSoc[index];
            outCore[i] = cpuRingCore[index];

            if (outState != null) {
                outState[i] = cpuRingState[index];
            }
        }

        return n;
    }

    private void beginForegroundLoad() {
        beginLoad(LOAD_FOREGROUND);
    }

    private void endForegroundLoad() {
        endLoad(LOAD_FOREGROUND);
    }

    private void beginBackgroundLoad() {
        beginLoad(LOAD_BACKGROUND);
    }

    private void endBackgroundLoad() {
        endLoad(LOAD_BACKGROUND);
    }

    private void beginLoad(int window) {
        loadStart[window] =
                SystemClock.elapsedRealtime();

        loadCpuStart[window] =
                Process.getElapsedCpuTime();

        loadCycles[window] = 0L;
        loadPings[window] = 0L;

        loadSnapshots[window] =
                NetLoadSnapshot.EMPTY;

        loadThreadBaseline[window] =
                ThreadCpuSampler.baseline();

        loadActive[window] = true;
    }

    private void endLoad(int window) {
        if (!loadActive[window]) {
            return;
        }

        loadSnapshots[window] =
                makeLoadSnapshot(
                        loadStart[window],
                        loadCpuStart[window],
                        loadCycles[window],
                        loadPings[window],
                        loadThreadBaseline[window]);

        loadActive[window] = false;
    }

    private NetLoadSnapshot makeLoadSnapshot(
            long start,
            long cpuStart,
            long cycles,
            long pings,
            java.util.Map<Integer, Long> threadBaseline) {

        if (start <= 0L) {
            return NetLoadSnapshot.EMPTY;
        }

        long now =
                SystemClock.elapsedRealtime();

        long windowMs =
                Math.max(
                        1L,
                        now - start);

        long cpuMs =
                Math.max(
                        0L,
                        Process.getElapsedCpuTime()
                                - cpuStart);

        double scale =
                60_000.0 / windowMs;

        ThreadCpuSampler.Slice slice =
                ThreadCpuSampler.sliceSince(
                        threadBaseline);

        int cores =
                Math.max(
                        1,
                        Runtime.getRuntime()
                                .availableProcessors());

        double socPercent =
                cpuMs * scale /
                (600.0 * cores);

        int topCore = -1;
        long topCoreMs = 0L;

        for (int i = 0;
             i < slice.perCoreMs.length;
             i++) {

            if (slice.perCoreMs[i] > topCoreMs) {
                topCoreMs = slice.perCoreMs[i];
                topCore = i;
            }
        }

        return new NetLoadSnapshot(
                windowMs,
                cpuMs * scale,
                cycles * scale,
                pings * scale,
                socPercent,
                topCore,
                topCoreMs * scale / 600.0,
                slice.mainMs * scale,
                slice.probeMs * scale,
                slice.otherMs * scale);
    }

    public synchronized NetHistorySnapshot getGraphHistory() {
        int storedCount = graphCount;

        if (storedCount <= 0) {
            return NetHistorySnapshot.EMPTY;
        }

        NetHistorySnapshot result =
                graphSnapshots[graphSnapshotIndex];

        graphSnapshotIndex ^= 1;

        long now =
                SystemClock.elapsedRealtime();

        int start =
                (graphPos -
                 storedCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        int count = 0;

        for (int i = 0;
             i < storedCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];
            long age = now - time;

            if (time == 0L ||
                age < 0L ||
                age > PING_STATS_WINDOW_MS) {

                continue;
            }

            result.times[count] = time;
            result.rx[count] = graphRx[index];
            result.tx[count] = graphTx[index];
            result.ping[count] = graphPing[index];
            result.pingMeasured[count] =
                    graphPingMeasured[index];
            result.pingFailed[count] =
                    graphPingFailed[index];
            result.stability[count] =
                    graphStability[index];
            result.probeState[count] =
                    graphProbeState[index];
            result.stabilityAlpha[count] =
                    graphStabilityAlpha[index];

            result.noResponse[count] =
                    graphNoResponse[index];

            result.quality[count] =
                    graphQuality[index];

            count++;
        }

        long median = responseP50;
        long reference = responseReferenceP50;

        result.setSizeAndStats(
                count,
                median,
                reference);

        return result;
    }

    private void start() {
        if (running) {
            return;
        }

        running = true;

        observerState =
                OBSERVER_DORMANT;

        handler.removeCallbacks(
                retentionTimeout);


        networkDirty = true;
        resetNetworkRetry();
        lastPingLaunch = 0;

        resetPhysicalWindow(true);
        resetLatencyHistory();
        resetGraphHistory();
        reachabilityEvidence.reset();

        currentActiveNetworkHandle = 0L;
        currentValidated = false;

        currentPhysicalTransport = -1;
        currentPhysicalIface = null;

        currentVpnOn = false;
        currentVpnIface = null;

        currentOperatorName = "";


        lastPhysicalIface = "";

        snapshot = NetSnapshot.EMPTY;

        synchronized (candidateNetworks) {
            candidateNetworks.clear();
        }

        screenInteractive =
                Receivers.isScreenInteractive(
                        powerManager);

        registerScreenReceiver();

        if (screenInteractive) {
            startActiveWork();
        }
    }

    private void stop() {
        if (!running) {
            return;
        }

        handler.removeCallbacks(
                retentionTimeout);

        running = false;

        stopActiveWork();

        setObserverState(
                OBSERVER_DORMANT,
                "monitor_stopped");
        unregisterScreenReceiver();


    }

    @Override
    public void onScreenStateChanged(
            boolean interactive) {

        screenInteractive = interactive;

        if (!running) {
            return;
        }

        if (interactive) {
            boolean hasUsers;

            synchronized (NetMonitor.class) {
                hasUsers =
                        instance == this &&
                        users > 0;
            }

            if (hasUsers) {
                onDemandActive();
            }

        } else {
            handler.removeCallbacks(
                    retentionTimeout);

            stopActiveWork();
            stopIfUnusedWhenDormant();
        }
    }

    private void onDemandActive() {
        handler.removeCallbacks(
                retentionTimeout);

        if (!running ||
            !screenInteractive) {

            return;
        }

        if (activeWork) {
            setObserverState(
                    OBSERVER_ACTIVE,
                    "consumer_acquired");
            return;
        }

        startActiveWork();
    }

    private void onNoUsers() {
        if (!running) {
            return;
        }

        handler.removeCallbacks(
                retentionTimeout);

        /*
         * Screen-off не имеет RETENTION:
         * production v1 там ничего не обещает.
         */
        if (!screenInteractive ||
            !activeWork) {

            stop();
            return;
        }

        /*
         * Последний Dashboard/HUD consumer ушёл.
         * Ещё 60 секунд продолжаем наблюдение,
         * чтобы быстрый возврат сохранил историю.
         */
        setObserverState(
                OBSERVER_RETENTION,
                "last_consumer_released");

        handler.postDelayed(
                retentionTimeout,
                RETENTION_MS);
    }

    private void finishRetention() {
        synchronized (NetMonitor.class) {
            if (instance != this ||
                users != 0 ||
                !running) {

                return;
            }
        }

        setObserverState(
                OBSERVER_DORMANT,
                "retention_expired");

        stop();
    }

    private void stopIfUnusedWhenDormant() {
        boolean noUsers;

        synchronized (NetMonitor.class) {
            noUsers =
                    instance == this &&
                    users == 0;
        }

        if (noUsers &&
            running &&
            !activeWork) {

            stop();
        }
    }

    private void setObserverState(
            int state,
            String reason) {

        if (observerState == state) {
            return;
        }

        observerState = state;
    }

    private void onSettingsChanged() {


        if (!running ||
            !activeWork ||
            !screenInteractive) {

            return;
        }

        handler.removeCallbacks(this);
        handler.post(this);
    }

    private void registerScreenReceiver() {
        if (screenReceiverRegistered) {
            return;
        }

        Receivers.registerScreen(
                context,
                screenReceiver);

        screenReceiverRegistered = true;
    }

    private void unregisterScreenReceiver() {
        if (!screenReceiverRegistered) {
            return;
        }

        try {
            context.unregisterReceiver(
                    screenReceiver);
        } catch (IllegalArgumentException ignored) {
        }

        screenReceiverRegistered = false;
    }

    private void startActiveWork() {
        if (!running ||
            activeWork ||
            !screenInteractive) {

            return;
        }

        activeWork = true;
        flowStability.reset();
        reachabilityEvidence.reset();
        trafficActiveUntil = 0L;
        ownProbeMaskUntil = 0L;

        setObserverState(
                OBSERVER_ACTIVE,
                "active_work_started");

        networkDirty = true;
        resetNetworkRetry();
        lastPingLaunch = 0;
        nextDnsLaunchAt = 0L;
        dnsNow = NetSnapshot.RESPONSE_UNKNOWN;
        dnsResultTargetIndex = -1;
        dnsTelemetry.reset();

        resetPhysicalWindow(true);

        lastPhysicalIface = "";

        synchronized (candidateNetworks) {
            candidateNetworks.clear();
        }

        connectivityManager
                .registerDefaultNetworkCallback(
                        networkWatcher);

        NetworkRequest physicalNetworks =
                new NetworkRequest.Builder()
                        .addCapability(
                                NetworkCapabilities
                                        .NET_CAPABILITY_INTERNET)
                        .addCapability(
                                NetworkCapabilities
                                        .NET_CAPABILITY_NOT_VPN)
                        .build();

        connectivityManager
                .registerNetworkCallback(
                        physicalNetworks,
                        this,
                        handler);

        handler.removeCallbacks(this);
        handler.post(this);
        publishState();
    }

    private void stopActiveWork() {
        if (!activeWork) {
            return;
        }

        activeWork = false;
        publishState();

        setObserverState(
                OBSERVER_DORMANT,
                "active_work_stopped");

        markProbeTailIfRunning(
                SystemClock.elapsedRealtime());


        handler.removeCallbacks(this);

        networkGeneration++;
        lastPingLaunch = 0;
        nextDnsLaunchAt = 0L;

        webProbeRunner.cancel();
        dnsProbeRunner.cancel();

        try {
            connectivityManager
                    .unregisterNetworkCallback(
                            networkWatcher);
        } catch (IllegalArgumentException ignored) {
        }

        try {
            connectivityManager
                    .unregisterNetworkCallback(
                            this);
        } catch (IllegalArgumentException ignored) {
        }

        synchronized (candidateNetworks) {
            candidateNetworks.clear();
        }

        resetPhysicalWindow(true);
        flowStability.reset();
        dnsBaseline.reset();
        ttfbBaseline.reset();
        reachabilityEvidence.reset();
        trafficActiveUntil = 0L;
        ownProbeMaskUntil = 0L;
    }

    @Override
    public void run() {
        if (!running ||
            !activeWork) {

            return;
        }

        if (!Receivers.isScreenInteractive(
                powerManager)) {
            screenInteractive = false;
            stopActiveWork();
            stopIfUnusedWhenDormant();
            return;
        }

        for (int window = 0;
             window < LOAD_WINDOW_COUNT;
             window++) {

            if (loadActive[window]) {
                loadCycles[window]++;
            }
        }

        long now = SystemClock.elapsedRealtime();

// #if DEVELOPMENT
        syncSimulationMode(now);
// #endif


        /*
         * Тумблеры Входящая / Исходящая / Пинг управляют
         * ТОЛЬКО составом строки HUD (их читает
         * OverlayService из настроек). Датчики, кольца,
         * пробы и графики живут всегда, пока работает
         * сервис: выключенное поле HUD не должно слепить
         * приложение.
         */
        boolean rxEnabled = true;
        boolean txEnabled = true;
        boolean latencyEnabled = true;

// #if DEVELOPMENT
        if (simulationEnabled &&
            !SimulationController.isRunning()) {

            snapshot = NetSnapshot.EMPTY;

            scheduleNextRun(
                    now,
                    rxEnabled,
                    txEnabled,
                    latencyEnabled);

            return;
        }

        SimulationSource.Frame simulationFrame =
                simulationEnabled
                        ? simulationSource.frame(
                                now,
                                SimulationController.scenarioIndex(),
                                latencyEnabled)
                        : null;

        if (simulationFrame != null) {
            applySimulationNetworkState(
                    now,
                    simulationFrame);
        }

// #endif
        if (
// #if DEVELOPMENT
            !simulationEnabled &&
// #endif
            networkDirty &&
            (nextNetworkRetryAt == 0L ||
             now >= nextNetworkRetryAt)) {

            refreshNetworkState(now);
        }

        if (latencyEnabled &&
            currentPhysicalTransport < 0) {

            probeNoResponse = false;
            probeRecoverySuccesses = 0;
            probeRecoveryCandidateSince = 0L;
            webNoResponseFailedMask = 0;
            webNoResponseCandidateSince = 0L;
            responseNow = NetSnapshot.RESPONSE_LOSS;
            responseP50 = NetSnapshot.RESPONSE_UNKNOWN;
            responseP95 = NetSnapshot.RESPONSE_UNKNOWN;
            responseJitter = NetSnapshot.RESPONSE_UNKNOWN;
        }

        String physicalIface = currentPhysicalIface;

        boolean flowEnabled =
                rxEnabled ||
                txEnabled;

        boolean trafficNeeded =
                flowEnabled ||
                latencyEnabled;

        long physicalRxBytes =
                trafficNeeded
                        ?
// #if DEVELOPMENT
                          simulationFrame != null
                                ? simulationFrame.rxBytes
                                :
// #endif
                                  readRx(physicalIface)
                        : TrafficStats.UNSUPPORTED;

        long physicalTxBytes =
                trafficNeeded
                        ?
// #if DEVELOPMENT
                          simulationFrame != null
                                ? simulationFrame.txBytes
                                :
// #endif
                                  readTx(physicalIface)
                        : TrafficStats.UNSUPPORTED;

        if (!same(
                physicalIface,
                lastPhysicalIface)) {

            resetPhysicalWindow();
            flowStability.reset();
            /*
             * Окна скорости следуют физическому интерфейсу.
             * Нормы задержек сбрасываются в applyNetworkState
             * вместе с поколением всего сетевого пути.
             */
            trafficActiveUntil = 0L;
        }

        boolean modeSampleAccepted = false;

        if (flowEnabled) {
            modeSampleAccepted =
                    core.updateSample(
                            now,
                            physicalRxBytes,
                            physicalTxBytes,
                            isOwnProbeMasked(now));

            if (modeSampleAccepted) {
                if (flowStability.isTrafficActive(now)) {
                    trafficActiveUntil =
                            now +
                            ACTIVE_TRAFFIC_HOLD_MS;
                }
            }
        }

        addPhysicalSample(
                now,
                physicalRxBytes,
                physicalTxBytes);


        /*
         * Верхний график сохраняет отзывчивое окно 2 секунды.
         * Полоса стабильности и working baseline используют
         * отдельную эффективную скорость за 6 секунд, чтобы
         * пакетная подача данных не выглядела серией фризов.
         */
        double physicalRxDisplayWindowRate =
                trafficNeeded
                        ? physicalWindowRate(
                                physicalRx,
                                now,
                                DISPLAY_RATE_WINDOW_MS,
                                0L)
                        : 0.0;

        double physicalTxDisplayWindowRate =
                trafficNeeded
                        ? physicalWindowRate(
                                physicalTx,
                                now,
                                DISPLAY_RATE_WINDOW_MS,
                                0L)
                        : 0.0;

        double physicalRxQualityRate =
                trafficNeeded
                        ? physicalWindowRate(
                                physicalRx,
                                now,
                                QUALITY_RATE_WINDOW_MS,
                                QUALITY_RATE_MIN_WINDOW_MS)
                        : 0.0;

        double physicalTxQualityRate =
                trafficNeeded
                        ? physicalWindowRate(
                                physicalTx,
                                now,
                                QUALITY_RATE_WINDOW_MS,
                                QUALITY_RATE_MIN_WINDOW_MS)
                        : 0.0;

        double physicalRxDisplayRate =
                displayPhysicalRate(
                        physicalRxDisplayWindowRate,
                        true,
                        currentPhysicalTransport >= 0);

        double physicalTxDisplayRate =
                displayPhysicalRate(
                        physicalTxDisplayWindowRate,
                        false,
                        currentPhysicalTransport >= 0);

        double physicalRxRate =
                rxEnabled
                        ? physicalRxDisplayRate
                        : 0.0;

        double physicalTxRate =
                txEnabled
                        ? physicalTxDisplayRate
                        : 0.0;


        /*
         * Классификатор канала получает НЕгейченные скорости:
         * переключатели HUD-метрик (rxEnabled/txEnabled)
         * влияют только на отображение, но не на модель
         * состояния канала. Гейченные physicalRxRate/
         * physicalTxRate остаются для графиков ниже.
         *
         * dnsNow/responseNow передаются сырыми long:
         * RESPONSE_LOSS (-1) — подтверждённый отказ,
         * RESPONSE_UNKNOWN (-2) — данных нет.
         */
        /*
         * «Инета нет» — транспорт умер, идёт переезд пути
         * либо reachability DEAD. Модель продолжает видеть
         * сырые байты (ретраи до провайдера — тоже данные
         * для классификаторов), а display-слой ниже
         * обнуляется: пользователь должен видеть ноль,
         * когда передачи в мир нет.
         */
        boolean offDisplay = isInternetOff();
        displayInternetOff = offDisplay;

        TrafficSnapshot trafficSnapshot =
                new TrafficSnapshot(
                        physicalRxDisplayRate,
                        physicalTxDisplayRate,
                        dnsNow,
                        responseNow,
                        !offDisplay,
                        screenInteractive,
                        now);

        core.probeMaxAgeMs = reachabilityMaxAgeMs();
        int channelState = core.beginDecision(trafficSnapshot);

        /*
         * Rate-стабильность питается тем же
         * стабилизированным состоянием канала:
         * одна истина направления.
         */
        sampleCpuRing(now);

        int quality = core.finishDecision(
                trafficSnapshot,
                physicalRxQualityRate,
                physicalTxQualityRate,
                flowEnabled && modeSampleAccepted);

        // A probe transition can be masked by a simultaneous rate FREEZE.
        // Preserve its independent historical component even if quality is unchanged.
        backfillGraphQuality(core.probeEvidenceSince(), core.nonRateQuality);

        currentQuality = quality;

        currentQualityReason = core.qualityReason;

// #if DEVELOPMENT
        if (simulationFrame != null) {
            injectSimulationProbeResults(
                    simulationFrame,
                    latencyEnabled);
        } else {
// #endif
            launchPingIfNeeded(now);

            launchDnsIfNeeded(
                    now,
                    latencyEnabled);
// #if DEVELOPMENT
        }
// #endif

        if (latencyEnabled) {
            updateReachabilityState(now);
            recalculateLatency(now);
        }

        if (flowEnabled) {
            updateNetworkQualityState();

        }

        addGraphSampleIfNeeded(
                now,
                rxEnabled,
                txEnabled,
                latencyEnabled,
                physicalRxRate,
                physicalTxRate);

        noNetworkEpisodes =
                countVisibleNoNetworkEpisodes(now);

        lossEpisodes =
                countVisibleNoResponseEpisodes(now);

        dropEpisodes =
                countVisibleFlowEpisodes(
                        now,
                        NetHistorySnapshot.STABILITY_UNSTABLE);

        freezeEpisodes =
                countVisibleFlowEpisodes(
                        now,
                        NetHistorySnapshot.STABILITY_FREEZE);

        lastPhysicalIface = safe(physicalIface);

        snapshot =
                new NetSnapshot(
                        currentPhysicalTransport,
                        currentPhysicalIface,
                        currentVpnOn,
                        currentVpnIface,
                        currentOperatorName,
                        displayInternetOff
                                ? 0.0
                                : physicalRxRate,
                        displayInternetOff
                                ? 0.0
                                : physicalTxRate,
                        dnsNow,
                        dnsResultTargetIndex,
                        dnsTelemetry.successPercent(
                                dnsResultTargetIndex),
                        responseNow,
                        responseP50,
                        responseP95,
                        responseJitter,
                        currentQuality,
                        currentQualityReason,
                        dropEpisodes,
                        freezeEpisodes,
                        noNetworkEpisodes,
                        lossEpisodes,
                        networkGeneration,
                        isInternetOff(),
                        channelStateStabilizer
                                .committedState());

        scheduleNextRun(
                now,
                rxEnabled,
                txEnabled,
                latencyEnabled);
    }

    private void scheduleNextRun(
            long now,
            boolean rxEnabled,
            boolean txEnabled,
            boolean latencyEnabled) {

        if (!running ||
            !activeWork) {

            return;
        }

        long delay = Long.MAX_VALUE;

        if (rxEnabled ||
            txEnabled ||
            latencyEnabled) {

            delay =
                    PollingIntervals.NET_MONITOR_MS;
        }

        /*
         * Graph events are published only on the shared
         * 500-ms monitor timeline. They stay pending until
         * the next RX/TX slot instead of creating extra
         * lower-graph timestamps.
         */

        if (
// #if DEVELOPMENT
            !simulationEnabled &&
// #endif
            networkDirty) {
            long retryDelay =
                    Math.max(
                            0L,
                            nextNetworkRetryAt - now);

            delay =
                    Math.min(
                            delay,
                            retryDelay);
        }

        if (delay != Long.MAX_VALUE) {
            handler.postDelayed(
                    this,
                    delay);
        }
    }

    private long currentPingInterval(
            long now) {

        return now <= trafficActiveUntil
                ? PING_ACTIVE_INTERVAL_MS
                : PING_IDLE_INTERVAL_MS;
    }

    private void launchDnsIfNeeded(
            long now,
            boolean latencyEnabled) {

        if (!latencyEnabled ||
            currentPhysicalTransport < 0 ||
            dnsProbeRunner.isRunning()) {

            return;
        }

        /*
         * Первый DNS после запуска не посылаем сразу
         * вместе с WEB-пробой — сначала назначаем
         * случайное время.
         */
        if (nextDnsLaunchAt == 0L) {
            scheduleNextDnsProbe(now);
            return;
        }

        if (now < nextDnsLaunchAt) {
            return;
        }

        int targetIndex =
                chooseDnsTarget();

        if (!dnsProbeRunner.launch(
                networkGeneration,
                targetIndex)) {

            return;
        }


        scheduleNextDnsProbe(now);
    }

    private void scheduleNextDnsProbe(long now) {
        boolean active =
                now <= trafficActiveUntil;

        long min = active
                ? DNS_ACTIVE_INTERVAL_MIN_MS
                : DNS_IDLE_INTERVAL_MIN_MS;

        long max = active
                ? DNS_ACTIVE_INTERVAL_MAX_MS
                : DNS_IDLE_INTERVAL_MAX_MS;

        long interval =
                ThreadLocalRandom.current()
                        .nextLong(
                                min,
                                max + 1L);

        nextDnsLaunchAt =
                now + interval;
    }

    private int chooseDnsTarget() {
        int count =
                DnsProbe.targetCount();

        if (count <= 1) {
            lastDnsTargetIndex = 0;
            return 0;
        }

        /*
         * Случайная цель, но не та же самая
         * инфраструктура два раза подряд.
         */
        int candidate =
                ThreadLocalRandom.current()
                        .nextInt(count - 1);

        if (lastDnsTargetIndex >= 0 &&
            candidate >= lastDnsTargetIndex) {

            candidate++;
        }

        lastDnsTargetIndex = candidate;

        return candidate;
    }

    private boolean isOwnProbeMasked(long now) {
        return webProbeRunner.isRunning() ||
                dnsProbeRunner.isRunning() ||
                now <= ownProbeMaskUntil;
    }

    private void extendOwnProbeTail(long now) {
        ownProbeMaskUntil =
                Math.max(
                        ownProbeMaskUntil,
                        now + OWN_PROBE_TAIL_MS);
    }

    private void markProbeTailIfRunning(long now) {
        if (webProbeRunner.isRunning() ||
            dnsProbeRunner.isRunning()) {

            extendOwnProbeTail(now);
        }
    }


    /*
     * Перекраска дисплейных колец назад до фактического
     * начала события. Классификаторы подтверждают
     * с задержкой (2 c rate-фриз, 2.5 c восстановление,
     * 5 c дедлайн проб) — график обязан совпадать
     * с точками начала и конца события, а не с моментами
     * уверенности. Прецедент: backfill GREY в v2.6 §7.2.
     * Работает только внутри кольца (60 c), O(128).
     */
    /*
     * Доводка метки события по видимой кривой.
     *
     * Классификатор ест 6-с сглаженное окно
     * (QUALITY_RATE_WINDOW_MS) — его пересечение порога
     * запаздывает за фронтом на ~3 с, а gating валидности
     * mode-семпла может добавить ещё. Пользователь
     * выравнивает глазом по изгибу отрисованной 2-с
     * кривой, лежащей в кольце graphRx/graphTx.
     *
     * Якорь — плато, а не наклон и не уровень: наклонный
     * проход умирает в плоском дне, уровневый наследует
     * лаг самой display-кривой. Последняя ячейка верхнего
     * плато (деградация) либо нижнего (восстановление) —
     * это и есть точка изгиба; фронт начинается
     * со следующей ячейки.
     *
     * Реплей MICRO_FREEZES на честной модели (6-с вход
     * классификатора, 2-с кольцо): совпадение
     * с фактическими границами обвалов ячейка в ячейку
     * на всех трёх циклах, обе границы.
     */
    private long refineFlowEdge(
            long since,
            boolean degrade) {

        if (since <= 0L) {
            return since;
        }

        int steps =
                Math.min(
                        graphCount,
                        GRAPH_HISTORY_SIZE);

        int start = -1;

        for (int back = 1;
             back <= steps;
             back++) {

            int index =
                    (graphPos -
                     back +
                     GRAPH_HISTORY_SIZE)
                    % GRAPH_HISTORY_SIZE;

            if (graphTimes[index] == 0L) {
                return since;
            }

            if (graphTimes[index] <= since) {
                start = index;
                break;
            }
        }

        if (start < 0) {
            return since;
        }

        /*
         * Проход 1: экстремум видимой кривой на спане
         * до 16 ячеек назад от метки. Для деградации —
         * верхнее плато (max), для восстановления —
         * нижнее (min).
         */
        double extreme = flowAt(start);
        int at = start;

        for (int guard = 0;
             guard < 16;
             guard++) {

            int prev =
                    (at - 1 +
                     GRAPH_HISTORY_SIZE)
                    % GRAPH_HISTORY_SIZE;

            if (graphTimes[prev] == 0L ||
                graphTimes[prev] >=
                        graphTimes[at]) {

                break;
            }

            at = prev;

            double value = flowAt(at);

            extreme =
                    degrade
                            ? Math.max(extreme, value)
                            : Math.min(extreme, value);
        }

        /*
         * Проход 2: последняя ячейка плато. 15% запаса
         * от вершины и 30% от дна перекрывают джиттер,
         * уже сглаженный display-окном; фронт даёт
         * десятки процентов на ячейку и в запас
         * не помещается. Фронт начинается со следующей
         * ячейки после плато.
         */
        double bar =
                degrade
                        ? extreme * 0.85
                        : extreme * 1.30 + 1.0;

        at = start;

        for (int guard = 0;
             guard <= 16;
             guard++) {

            double value = flowAt(at);

            boolean anchor =
                    degrade
                            ? value >= bar
                            : value <= bar;

            if (anchor) {
                return graphTimes[at] +
                        GRAPH_SAMPLE_MS;
            }

            int prev =
                    (at - 1 +
                     GRAPH_HISTORY_SIZE)
                    % GRAPH_HISTORY_SIZE;

            if (graphTimes[prev] == 0L ||
                graphTimes[prev] >=
                        graphTimes[at]) {

                break;
            }

            at = prev;
        }

        return since;
    }

    private double flowAt(int index) {
        double rx = graphRx[index];
        double tx = graphTx[index];

        return (Double.isNaN(rx) ? 0.0 : rx) +
               (Double.isNaN(tx) ? 0.0 : tx);
    }

    private void backfillGraphStability(
            long fromTime,
            int state) {

        if (fromTime <= 0L) {
            return;
        }

        int steps =
                Math.min(
                        graphCount,
                        GRAPH_HISTORY_SIZE);

        for (int back = 1;
             back <= steps;
             back++) {

            int index =
                    (graphPos -
                     back +
                     GRAPH_HISTORY_SIZE)
                    % GRAPH_HISTORY_SIZE;

            if (graphTimes[index] == 0L ||
                graphTimes[index] < fromTime) {

                break;
            }

            if (!graphRateEligible[index] || graphStability[index] ==
                    NetHistorySnapshot.STABILITY_NO_INTERNET) break;
            graphStability[index] = state;
            graphStabilityAlpha[index] = 255;
        }
    }

    private void backfillGraphQuality(long fromTime, int verdict) {
        QualityTimeline.backfillProbe(graphTimes, graphQuality, graphNonRateQuality,
                graphRateEligible, graphStability, graphPos, graphCount, fromTime, verdict);
    }

    private void updateNetworkQualityState() {
        if (!flowStability.hasStateChanged()) {
            return;
        }

        int rateState =
                flowStability.getState();

        boolean rateDegrade =
                rateState !=
                        FlowStabilityMonitor.NORMAL;

        long rateEdge =
                refineFlowEdge(
                        flowStability
                                .lastTransitionSince(),
                        rateDegrade);

        backfillGraphStability(
                rateEdge,
                rateState ==
                        FlowStabilityMonitor.FREEZE
                        ? NetHistorySnapshot.STABILITY_FREEZE
                        : rateState ==
                                FlowStabilityMonitor.UNSTABLE
                                ? NetHistorySnapshot
                                        .STABILITY_UNSTABLE
                                : NetHistorySnapshot
                                        .STABILITY_STABLE);

        /*
         * Кольцо качества перекрашивается здесь же:
         * это единственная точка, где переход rate-улики
         * известен сразу и с точной меткой. Тик-порядок
         * блока вердикта и гейтинг семплов сюда
         * не дотягиваются.
         */
        QualityTimeline.backfillRate(graphTimes, graphQuality, graphNonRateQuality,
                graphRateEligible, graphPos, graphCount, rateEdge, rateState);

        if (rateState ==
                FlowStabilityMonitor.NORMAL) {

            return;
        }
    }






    private long reachabilityMaxAgeMs() {
        return observerState == OBSERVER_RETENTION
                ? ReachabilityEvidence.RETENTION_MAX_AGE_MS
                : ReachabilityEvidence.ACTIVE_MAX_AGE_MS;
    }

    private void updateReachabilityState(long now) {
        currentReachability =
                ReachabilityClassifier.classify(
                        reachabilityEvidence,
                        now,
                        reachabilityMaxAgeMs(),
                        flowStability.isTrafficActive(now),
                        activeWork &&
                        observerState != OBSERVER_DORMANT);

    }

    private boolean isInternetOff() {
        return currentPhysicalTransport < 0 ||
                networkRecoveryPending ||
                currentReachability ==
                        ReachabilityClassifier.DEAD;
    }

    private int currentFlowState(
            boolean enabled) {

        if (!enabled) {
            return NetHistorySnapshot.STABILITY_UNKNOWN;
        }

        if (isInternetOff()) {
            return NetHistorySnapshot.STABILITY_NO_INTERNET;
        }

        if (!core.rateEligible) {
            return NetHistorySnapshot.STABILITY_UNKNOWN;
        }

        if (flowStability.hasCurrentRateEvidence()) {
            if (flowStability.getState() ==
                    FlowStabilityMonitor.FREEZE) {

                return NetHistorySnapshot.STABILITY_FREEZE;
            }

            if (flowStability.getState() ==
                    FlowStabilityMonitor.UNSTABLE) {

                return NetHistorySnapshot.STABILITY_UNSTABLE;
            }
        }

        if (currentQuality ==
                QualityClassifier.UNKNOWN) {

            return NetHistorySnapshot.STABILITY_UNKNOWN;
        }

        int channel =
                channelStateStabilizer.committedState();

        if (channel ==
                ChannelStateClassifier.IDLE) {

            return NetHistorySnapshot.STABILITY_UNKNOWN;
        }

        return flowStability.workingReadyFor(channel)
                ? NetHistorySnapshot.STABILITY_STABLE
                : NetHistorySnapshot.STABILITY_UNKNOWN;
    }

    private int currentProbeState(
            boolean enabled) {

        if (!enabled) {
            return NetHistorySnapshot.STABILITY_UNKNOWN;
        }

        if (isInternetOff()) {
            return NetHistorySnapshot.STABILITY_NO_INTERNET;
        }

        if (probeNoResponse) {
            return NetHistorySnapshot.STABILITY_NO_RESPONSE;
        }

        return NetHistorySnapshot.STABILITY_STABLE;
    }

    private int currentStabilityAlpha(
            long now,
            int state) {

        if (state ==
                NetHistorySnapshot.STABILITY_UNKNOWN) {

            return 0;
        }

        if (state ==
                NetHistorySnapshot.STABILITY_NO_INTERNET ||
            state ==
                NetHistorySnapshot.STABILITY_NO_RESPONSE ||
            state ==
                NetHistorySnapshot.STABILITY_UNSTABLE ||
            state ==
                NetHistorySnapshot.STABILITY_FREEZE) {

            return 255;
        }

        long age =
                reachabilityEvidence.ageMs(now);

        if (age < 0L) {
            return 0;
        }

        long maxAge =
                reachabilityMaxAgeMs();

        if (age >= maxAge) {
            return 0;
        }

        long fadeStart =
                Math.min(
                        5_000L,
                        maxAge / 2L);

        if (age <= fadeStart) {
            return 255;
        }

        long fadeWindow =
                Math.max(
                        1L,
                        maxAge - fadeStart);

        return (int) Math.max(
                32L,
                255L -
                (223L *
                 (age - fadeStart) /
                 fadeWindow));
    }

    private void launchPingIfNeeded(long now) {
        if (currentPhysicalTransport < 0) {

            return;
        }

        long interval =
                currentPingInterval(now);

        if (webProbeRunner.isRunning() ||
            now - lastPingLaunch < interval) {

            return;
        }

        int targetIndex = pingTargetIndex;

        pingTargetIndex =
                (pingTargetIndex + 1)
                % ResponseProbe.targetCount();

        if (!webProbeRunner.launch(
                networkGeneration,
                targetIndex)) {

            return;
        }


        lastPingLaunch = now;
        currentWebAttemptStartedAt = now;

        for (int window = 0;
             window < LOAD_WINDOW_COUNT;
             window++) {

            if (loadActive[window]) {
                loadPings[window]++;
            }
        }
    }

    @Override
    public void onAvailable(Network network) {

        synchronized (candidateNetworks) {
            if (!candidateNetworks.contains(network)) {
                candidateNetworks.add(network);
            }
        }

        markNetworkDirty();
    }

    @Override
    public void onLost(Network network) {

        synchronized (candidateNetworks) {
            candidateNetworks.remove(network);
        }

        markNetworkDirty();
    }

    @Override
    public void onCapabilitiesChanged(
            Network network,
            NetworkCapabilities capabilities) {


        markNetworkDirty();
    }

    @Override
    public void onLinkPropertiesChanged(
            Network network,
            LinkProperties properties) {


        markNetworkDirty();
    }

    @Override
    public void markNetworkDirty() {
        networkDirty = true;
        resetNetworkRetry();

        synchronized (NetMonitor.class) {
            if (instance == this && running && activeWork) {
                handler.removeCallbacks(this);
                handler.post(this);
            }
        }
    }

// #if DEVELOPMENT
    private void syncSimulationMode(long now) {
        boolean requested =
                SimulationController.isEnabled();

        long revision =
                SimulationController.revision();

        if (requested == simulationEnabled &&
            revision == simulationRevision) {

            return;
        }

        simulationEnabled =
                requested;

        simulationRevision =
                revision;

        networkGeneration++;

        markProbeTailIfRunning(now);

        webProbeRunner.cancel();
        dnsProbeRunner.cancel();

        resetPhysicalWindow(true);
        resetLatencyHistory();
        resetGraphHistory();

        reachabilityEvidence.reset();
        dnsTelemetry.reset();

        lastPingLaunch = 0L;
        nextDnsLaunchAt = 0L;

        dnsNow =
                NetSnapshot.RESPONSE_UNKNOWN;

        dnsResultTargetIndex = -1;

        currentActiveNetworkHandle = 0L;
        currentValidated = false;

        currentPhysicalTransport = -1;
        currentPhysicalIface = null;

        currentVpnOn = false;
        currentVpnIface = null;

        currentOperatorName = "";

        lastPhysicalIface = "";

        snapshot =
                NetSnapshot.EMPTY;

        simulationSource.reset(now);

        networkDirty =
                !simulationEnabled;

        resetNetworkRetry();
    }

    private void applySimulationNetworkState(
            long now,
            SimulationSource.Frame frame) {

        applyNetworkState(
                now,
                frame.networkHandle,
                frame.validated,
                frame.physicalTransport,
                frame.physicalIface,
                frame.vpnOn,
                frame.vpnIface,
                frame.operatorName,
                false);
    }

    private void injectSimulationProbeResults(
            SimulationSource.Frame frame,
            boolean latencyEnabled) {

        if (!latencyEnabled ||
            currentPhysicalTransport < 0) {

            return;
        }

        if (frame.webStarted &&
            frame.webAttemptStartedAt > 0L) {

            currentWebAttemptStartedAt =
                    frame.webAttemptStartedAt;
        }

        if (frame.webDue &&
            frame.webTarget >= 0) {

            consumeWebProbeResult(
                    frame.webLatency,
                    frame.webTarget,
                    networkGeneration,
                    frame.webDeadline,
                    frame.webPathReachable,
                    frame.webErrorClass);
        }

        if (frame.dnsDue &&
            frame.dnsTarget >= 0) {

            consumeDnsProbeResult(
                    frame.dnsLatency,
                    frame.dnsTarget,
                    networkGeneration,
                    frame.dnsDeadline);
        }
    }

// #endif
    private void refreshNetworkState(long now) {
        networkDirty = false;

        Network active =
                connectivityManager.getActiveNetwork();

        NetworkCapabilities caps =
                active != null
                        ? connectivityManager
                                .getNetworkCapabilities(active)
                        : null;

        long handle =
                active != null
                        ? active.getNetworkHandle()
                        : 0L;

        boolean validated =
                caps != null &&
                caps.hasCapability(
                        NetworkCapabilities
                                .NET_CAPABILITY_VALIDATED);

        boolean vpnOn =
                caps != null &&
                caps.hasTransport(
                        NetworkCapabilities.TRANSPORT_VPN);

        int transport =
                getPhysicalTransport(
                        caps);

        String vpnIface = null;

        if (vpnOn &&
            active != null) {

            LinkProperties lp =
                    connectivityManager
                            .getLinkProperties(active);

            if (lp != null) {
                vpnIface =
                        lp.getInterfaceName();
            }
        }

        String physicalIface =
                findPhysicalInterface(
                        transport);

        String operator =
                transport ==
                        NetworkCapabilities.TRANSPORT_CELLULAR
                        ? getOperatorName()
                        : "";

        applyNetworkState(
                now,
                handle,
                validated,
                transport,
                physicalIface,
                vpnOn,
                vpnIface,
                operator,
                true);
    }

    /*
     * Общая production-логика смены
     * физического пути / VPN / Network handle.
     *
     * REAL и SIM отличаются только источником входа.
     */
    private void applyNetworkState(
            long now,
            long handle,
            boolean validated,
            int transport,
            String physicalIface,
            boolean vpnOn,
            String vpnIface,
            String operatorName,
            boolean retryMissingIface) {

        boolean handleChanged =
                handle !=
                        currentActiveNetworkHandle;

        boolean sourceChanged =
                handleChanged ||

                transport !=
                        currentPhysicalTransport ||

                vpnOn !=
                        currentVpnOn ||

                (physicalIface != null &&
                 currentPhysicalIface != null &&
                 !same(
                         physicalIface,
                         currentPhysicalIface)) ||

                (vpnIface != null &&
                 currentVpnIface != null &&
                 !same(
                         vpnIface,
                         currentVpnIface));

        boolean transitionFromExistingPath =
                sourceChanged &&
                currentPhysicalTransport >= 0;

        boolean changed =
                sourceChanged ||

                !same(
                        physicalIface,
                        currentPhysicalIface) ||

                !same(
                        vpnIface,
                        currentVpnIface);

        currentActiveNetworkHandle =
                handle;

        currentValidated =
                validated;

        currentPhysicalTransport =
                transport;

        currentPhysicalIface =
                physicalIface;

        currentVpnOn =
                vpnOn;

        currentVpnIface =
                vpnIface;

        currentOperatorName =
                operatorName != null
                        ? operatorName
                        : "";

        networkDirty =
                retryMissingIface &&
                transport >= 0 &&
                physicalIface == null;

        if (networkDirty) {
            scheduleNetworkRetry(
                    now);
        } else {
            resetNetworkRetry();
        }

        if (changed) {
            long previousResponseReference =
                    responseReferenceP50 >= 0
                            ? responseReferenceP50
                            : responseP50;

            boolean keepNetworkRecovery =
                    networkRecoveryPending ||
                    transitionFromExistingPath;

            networkGeneration++;

            reachabilityEvidence.reset();

            markProbeTailIfRunning(
                    now);

            resetPhysicalWindow();
            resetLatencyHistory();

            // A new handle/transport/interface/VPN path must learn its own norm.
            // validated alone is evidence, not a path identity change.
            dnsBaseline.reset();
            ttfbBaseline.reset();

            // Graph fallback only: do not feed the previous path's median into
            // the new baselines or use it to decide network/GREY recovery.
            if (previousResponseReference >= 0) {
                responseReferenceP50 =
                        previousResponseReference;
            }

            networkRecoveryPending =
                    keepNetworkRecovery;

            graphPingBreakPending =
                    false;

            if (transitionFromExistingPath) {
                graphNoInternetTransitionPending =
                        true;
            }

            lastPingLaunch = 0L;
            nextDnsLaunchAt = 0L;

            dnsNow =
                    NetSnapshot.RESPONSE_UNKNOWN;

            dnsResultTargetIndex = -1;

            dnsTelemetry.reset();

            webProbeRunner.cancel();
            dnsProbeRunner.cancel();
        }

        reachabilityEvidence.recordSystem(
                now,
                currentPhysicalTransport >= 0,
                currentValidated);
    }

    private int getPhysicalTransport(
            NetworkCapabilities caps) {

        if (caps == null) {
            return -1;
        }

        if (caps.hasTransport(
                NetworkCapabilities.TRANSPORT_WIFI)) {

            return NetworkCapabilities.TRANSPORT_WIFI;
        }

        if (caps.hasTransport(
                NetworkCapabilities.TRANSPORT_CELLULAR)) {

            return NetworkCapabilities.TRANSPORT_CELLULAR;
        }

        if (caps.hasTransport(
                NetworkCapabilities.TRANSPORT_ETHERNET)) {

            return NetworkCapabilities.TRANSPORT_ETHERNET;
        }

        if (caps.hasTransport(
                NetworkCapabilities.TRANSPORT_USB)) {

            return NetworkCapabilities.TRANSPORT_USB;
        }

        return -1;
    }

    private String findPhysicalInterface(int transport) {
        if (transport < 0) {
            return null;
        }

        String bestIface = null;
        int bestScore = -1;

        ArrayList<Network> networks;

        synchronized (candidateNetworks) {
            networks =
                    new ArrayList<>(
                            candidateNetworks);
        }

        for (Network network : networks) {
            NetworkCapabilities caps =
                    connectivityManager
                            .getNetworkCapabilities(network);

            if (caps == null) {
                continue;
            }

            if (caps.hasTransport(
                    NetworkCapabilities.TRANSPORT_VPN)) {
                continue;
            }

            if (!caps.hasTransport(transport)) {
                continue;
            }

            if (!caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                continue;
            }

            LinkProperties properties =
                    connectivityManager
                            .getLinkProperties(network);

            if (properties == null ||
                properties.getInterfaceName() == null) {

                continue;
            }

            int score = 0;

            if (caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {

                score += 4;
            }

            if (caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)) {

                score += 2;
            }

            if (score > bestScore) {
                bestScore = score;
                bestIface =
                        properties.getInterfaceName();
            }
        }

        return bestIface;
    }

    private String getOperatorName() {
        if (telephonyManager == null) {
            return "unknown";
        }

        int subscriptionId =
                SubscriptionManager
                        .getActiveDataSubscriptionId();

        TelephonyManager manager =
                telephonyManager;

        if (subscriptionId !=
                SubscriptionManager.INVALID_SUBSCRIPTION_ID) {

            manager =
                    manager.createForSubscriptionId(
                            subscriptionId);
        }

        String name =
                manager.getNetworkOperatorName();

        if (name == null ||
            name.trim().isEmpty()) {

            return "unknown";
        }

        return name;
    }

    private void scheduleNetworkRetry(long now) {
        int index =
                Math.min(
                        networkRetryStep,
                        NETWORK_RETRY_DELAYS_MS.length - 1);

        nextNetworkRetryAt =
                now +
                NETWORK_RETRY_DELAYS_MS[index];

        if (networkRetryStep <
                NETWORK_RETRY_DELAYS_MS.length - 1) {

            networkRetryStep++;
        }
    }

    private void resetNetworkRetry() {
        nextNetworkRetryAt = 0L;
        networkRetryStep = 0;
    }

    private long readRx(String iface) {
        if (iface == null) {
            return TrafficStats.UNSUPPORTED;
        }

        return TrafficStats.getRxBytes(iface);
    }

    private long readTx(String iface) {
        if (iface == null) {
            return TrafficStats.UNSUPPORTED;
        }

        return TrafficStats.getTxBytes(iface);
    }

    private void addPhysicalSample(long time, long rx, long tx) {
        core.window.addPhysicalSample(time, rx, tx);
    }

    private double physicalWindowRate(long[] bytes, long now,
            long windowMs, long minimumWindowMs) {
        return core.window.physicalWindowRate(bytes, now, windowMs, minimumWindowMs);
    }

    private double displayPhysicalRate(double measuredRate, boolean rx, boolean pathPresent) {
        return core.window.displayPhysicalRate(measuredRate, rx, pathPresent);
    }

    private void resetPhysicalWindow() {
        resetPhysicalWindow(false);
    }

    private void resetPhysicalWindow(boolean clearDisplayRates) {
        core.window.resetPhysicalWindow(clearDisplayRates);
    }

    private double rate(
            long current,
            long previous,
            long dtMs) {

        if (current == TrafficStats.UNSUPPORTED ||
            previous == TrafficStats.UNSUPPORTED ||
            current < previous ||
            dtMs <= 0) {

            return 0.0;
        }

        return (current - previous)
                * 1000.0 / dtMs;
    }

    private void consumeDnsProbeResult(
            long latency,
            int targetIndex,
            long generation,
            boolean deadline) {

        long now =
                SystemClock.elapsedRealtime();

// #if DEVELOPMENT
        if (!simulationEnabled) {
// #endif
            extendOwnProbeTail(now);
// #if DEVELOPMENT
        }
// #endif



        if (!running ||
            !activeWork ||
            generation != networkGeneration) {

            return;
        }

        if (targetIndex < 0 ||
            targetIndex >= DnsProbe.targetCount()) {

            return;
        }

        /*
         * Пока это независимый сырой сенсор.
         *
         * Не влияет на:
         * responseNow
         * FREEZE
         * LOSS
         * WEB-график
         */
        reachabilityEvidence.recordDirectDns(
                now,
                targetIndex,
                ReachabilityEvidence.outcome(
                        latency,
                        deadline));

        updateReachabilityState(now);

        dnsTelemetry.record(
                now,
                targetIndex,
                latency);

        core.recordDnsResult(now);
        dnsNow = latency;
        dnsResultTargetIndex = targetIndex;
    }

    private void consumeWebProbeResult(
            long latency,
            int targetIndex,
            long generation,
            boolean deadline,
            boolean pathReachable,
            String errorClass) {

        /*
         * WebProbeRunner возвращает результат на main looper.
         * NetMonitor больше не владеет worker/deadline state.
         */
        long now =
                SystemClock.elapsedRealtime();

// #if DEVELOPMENT
        if (!simulationEnabled) {
// #endif
            extendOwnProbeTail(now);
// #if DEVELOPMENT
        }
// #endif



        if (!running ||
            !activeWork ||
            generation != networkGeneration) {

            scheduleAfterPingResult(
                    now);

            return;
        }

        if (targetIndex < 0 ||
            targetIndex >=
                    ResponseProbe.targetCount()) {

            scheduleAfterPingResult(
                    now);

            return;
        }

        lastWebResultAt = now;

        reachabilityEvidence.recordWeb(
                now,
                targetIndex,
                ReachabilityEvidence.webOutcome(
                        latency,
                        deadline,
                        pathReachable));


        boolean physicalOffline =
                currentPhysicalTransport < 0;

        /*
         * Reachability и GREY решают разные задачи.
         *
         * Reachability объединяет WEB/DNS/Android evidence.
         * GREY означает только то, что WEB-сенсор как класс
         * перестал давать достоверный TTFB.
         */
        updateReachabilityState(now);

        long attemptStartedAt =
                currentWebAttemptStartedAt > 0L
                        ? currentWebAttemptStartedAt
                        : now;

        currentWebAttemptStartedAt = 0L;
        core.recordWebResult(now, latency, attemptStartedAt);

        updateProbeResponseState(
                physicalOffline,
                latency >= 0,
                targetIndex,
                now,
                attemptStartedAt);

        if (!physicalOffline &&
            latency < 0L) {

            markFailedWebAttempt(
                    attemptStartedAt,
                    now);
        }

        /*
         * Одиночная WEB-цель остаётся только сырым сенсором.
         * Она не объявляет FREEZE или LOSS всей сети.
         */
        long aggregateLatency =
                MonitoringCore.aggregateWebLatency(physicalOffline, latency);

        latencyTimes[latencyPos] =
                now;

        latencyValues[latencyPos] =
                aggregateLatency;

        latencyProbeOk[latencyPos] =
                aggregateLatency >= 0;

        latencyPos =
                (latencyPos + 1)
                % latencyTimes.length;

        if (latencyCount <
                latencyTimes.length) {

            latencyCount++;
        }

        responseNow =
                aggregateLatency;

        if (aggregateLatency >= 0) {
            recordSuccessfulWebAttempt(
                    attemptStartedAt,
                    now,
                    aggregateLatency);
        }

        scheduleAfterPingResult(
                now);
    }

    private void recordSuccessfulWebAttempt(
            long attemptStartedAt,
            long now,
            long latency) {

        if (latency < 0L) {
            return;
        }

        /*
         * Результат становится известен сейчас,
         * но измеренная WEB-операция началась раньше.
         *
         * Все WEB-маркеры используют одну семантику:
         * timestamp запуска попытки.
         */
        graphHoldPing = latency;
        graphHoldPingAt = now;

        graphPingPending = false;
        graphPendingPing =
                NetSnapshot.RESPONSE_UNKNOWN;

        if (attemptStartedAt <= 0L ||
            graphCount <= 0) {

            /*
             * Защитный fallback: если исторического
             * slot ещё нет, точка попадёт в следующий.
             */
            graphPingPending = true;
            graphPendingPing = latency;
            return;
        }

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        int markerIndex = -1;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];

            if (time == 0L ||
                time > now) {

                continue;
            }

            /*
             * Первый общий 500-мс slot,
             * находящийся не раньше запуска WEB-пробы.
             */
            if (time >= attemptStartedAt) {
                markerIndex = index;
                break;
            }
        }

        if (markerIndex < 0) {
            graphPingPending = true;
            graphPendingPing = latency;
            return;
        }

        boolean insideAttempt = false;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            if (index == markerIndex) {
                insideAttempt = true;
            }

            if (!insideAttempt) {
                continue;
            }

            long time = graphTimes[index];

            if (time == 0L ||
                time > now) {

                continue;
            }

            /*
             * Итоговый TTFB относится ко всей операции
             * от запуска до получения результата.
             * Поэтому прежний HOLD внутри этого интервала
             * заменяется фактическим значением попытки.
             */
            graphPing[index] = latency;
        }

        /*
         * Реальная точка рисуется только в начале попытки.
         * В остальных slot остаётся обычный HOLD.
         */
        graphPingMeasured[markerIndex] = true;
    }

    private void updateProbeResponseState(
            boolean physicalOffline,
            boolean ttfbSuccess,
            int targetIndex,
            long now,
            long attemptStartedAt) {

        if (physicalOffline) {
            probeNoResponse = false;
            probeRecoverySuccesses = 0;
            probeRecoveryCandidateSince = 0L;
            webNoResponseFailedMask = 0;
            webNoResponseCandidateSince = 0L;
            return;
        }

        if (ttfbSuccess) {
            /*
             * GOLD handoff заканчивается только первой
             * успешной WEB-пробой нового пути.
             */
            networkRecoveryPending = false;

            if (probeNoResponse) {
                /*
                 * Из подтверждённого GREY выходим только
                 * после трёх последовательных успешных WEB.
                 * После подтверждения визуальная граница
                 * восстановления возвращается к первому
                 * success этой непрерывной серии.
                 */
                if (probeRecoverySuccesses == 0) {
                    probeRecoveryCandidateSince =
                            attemptStartedAt > 0L &&
                            attemptStartedAt <= now
                                    ? attemptStartedAt
                                    : now;
                }

                probeRecoverySuccesses++;

                if (probeRecoverySuccesses >= 3) {
                    long recoveryAnchor =
                            probeRecoveryCandidateSince > 0L
                                    ? probeRecoveryCandidateSince
                                    : now;

                    probeNoResponse = false;
                    probeRecoverySuccesses = 0;
                    probeRecoveryCandidateSince = 0L;
                    webNoResponseFailedMask = 0;
                    webNoResponseCandidateSince = 0L;

                    backfillProbeRecovery(
                            now,
                            recoveryAnchor);
                }

                return;
            }

            /*
             * Успех до quorum отменяет pending GREY:
             * WEB-сенсор по-прежнему способен дать TTFB.
             */
            probeRecoverySuccesses = 0;
            probeRecoveryCandidateSince = 0L;
            webNoResponseFailedMask = 0;
            webNoResponseCandidateSince = 0L;
            return;
        }

        if (probeNoResponse) {
            /*
             * Любой fail сбрасывает recovery-серию.
             */
            probeRecoverySuccesses = 0;
            probeRecoveryCandidateSince = 0L;
            return;
        }

        probeRecoverySuccesses = 0;
        probeRecoveryCandidateSince = 0L;

        if (webNoResponseFailedMask == 0) {
            webNoResponseCandidateSince =
                    attemptStartedAt > 0L &&
                    attemptStartedAt <= now
                            ? attemptStartedAt
                            : now;
        }

        webNoResponseFailedMask |=
                1 << targetIndex;

        int allTargetsMask =
                (1 << ResponseProbe.targetCount()) - 1;

        if ((webNoResponseFailedMask & allTargetsMask) !=
                allTargetsMask) {

            return;
        }

        /*
         * Все независимые WEB-цели успели не дать TTFB
         * после последнего успеха: GREY подтверждён.
         */
        probeNoResponse = true;

        long anchor =
                webNoResponseCandidateSince > 0L
                        ? webNoResponseCandidateSince
                        : now;

        webNoResponseFailedMask = 0;
        webNoResponseCandidateSince = 0L;

        backfillProbeNoResponse(
                now,
                anchor);
    }

    private void markFailedWebAttempt(
            long attemptStartedAt,
            long now) {

        if (attemptStartedAt <= 0L ||
            graphCount <= 0) {

            graphWebFailPending = true;
            return;
        }

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        int firstAtOrAfter = -1;
        int lastBefore = -1;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];

            if (time == 0L ||
                time > now) {

                continue;
            }

            /*
             * История имеет шаг 500 мс.
             * Берём первый slot не раньше запуска probe.
             */
            if (time >= attemptStartedAt) {
                firstAtOrAfter = index;
                break;
            }

            lastBefore = index;
        }

        int markerIndex =
                firstAtOrAfter >= 0
                        ? firstAtOrAfter
                        : lastBefore;

        if (markerIndex >= 0) {
            /*
             * Маркер относится к началу зависшей попытки.
             *
             * До подтверждения GREY он остаётся невидимым.
             * После quorum и backfill появляется на
             * правильном историческом timestamp.
             */
            graphPingFailed[markerIndex] = true;

        } else {
            /*
             * Защитный fallback при отсутствии slot:
             * событие не теряется и попадёт в следующий.
             */
            graphWebFailPending = true;
        }
    }

    private void backfillProbeNoResponse(
            long now,
            long anchor) {

        if (anchor <= 0L ||
            graphCount <= 0) {

            return;
        }

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];

            if (time == 0L ||
                time < anchor ||
                time > now) {

                continue;
            }

            /*
             * GOLD имеет приоритет над GREY.
             */
            if (graphProbeState[index] ==
                    NetHistorySnapshot.STABILITY_NO_INTERNET) {

                continue;
            }

            graphProbeState[index] =
                    NetHistorySnapshot.STABILITY_NO_RESPONSE;

            graphStabilityAlpha[index] = 255;
            graphNoResponse[index] = true;

        }
    }

    private void backfillProbeRecovery(
            long now,
            long anchor) {

        if (anchor <= 0L ||
            graphCount <= 0) {

            return;
        }

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];

            if (time == 0L ||
                time < anchor ||
                time > now) {

                continue;
            }

            /*
             * Меняем только подтверждённый GREY.
             * GOLD и любые другие состояния не трогаем.
             */
            if (graphProbeState[index] !=
                    NetHistorySnapshot.STABILITY_NO_RESPONSE) {

                continue;
            }

            graphProbeState[index] =
                    NetHistorySnapshot.STABILITY_STABLE;

            graphStabilityAlpha[index] = 255;
            graphNoResponse[index] = false;
        }
    }

    private void scheduleAfterPingResult(
            long now) {

        /*
         * WEB result уже обработан на main looper.
         * Ничего не форсируем: следующий обычный run()
         * опубликует его в общем 500-мс slot одновременно
         * с RX/TX и stability.
         */
    }

    private void resetLatencyHistory() {
        core.clearWebResult();
        latencyPos = 0;
        latencyCount = 0;

        pingTargetIndex = 0;
        trafficActiveUntil = 0L;
        ownProbeMaskUntil = 0L;

        Arrays.fill(
                latencyTimes,
                0L);

        Arrays.fill(
                latencyValues,
                NetSnapshot.RESPONSE_UNKNOWN);

        Arrays.fill(
                latencyProbeOk,
                true);

        probeNoResponse = false;
        probeRecoverySuccesses = 0;
        probeRecoveryCandidateSince = 0L;
        webNoResponseFailedMask = 0;
        webNoResponseCandidateSince = 0L;
        networkRecoveryPending = false;
        currentReachability =
                ReachabilityClassifier.UNKNOWN;

        responseNow = NetSnapshot.RESPONSE_UNKNOWN;
        responseP50 = NetSnapshot.RESPONSE_UNKNOWN;
        responseReferenceP50 = NetSnapshot.RESPONSE_UNKNOWN;
        lastWebResultAt = 0L;
        currentWebAttemptStartedAt = 0L;
        responseSuccessCount = 0;

        noNetworkEpisodes = 0;
        lossEpisodes = 0;

        graphPingPending = false;
        graphWebFailPending = false;
        graphPendingPing =
                NetSnapshot.RESPONSE_UNKNOWN;
        graphHoldPing =
                NetSnapshot.RESPONSE_UNKNOWN;
        graphHoldPingAt = 0L;
        graphPingBreakPending = true;
        graphNoInternetTransitionPending = false;
    }

    private void recalculateLatency(
            long now) {

        int successCount = 0;
        int samples = 0;

        int lossEpisodeCount = 0;

        boolean inLoss = false;

        int start =
                (latencyPos -
                 latencyCount +
                 latencyTimes.length)
                % latencyTimes.length;

        for (int i = 0;
             i < latencyCount;
             i++) {

            int index =
                    (start + i)
                    % latencyTimes.length;

            long time =
                    latencyTimes[index];

            long age =
                    now - time;

            if (time == 0 ||
                age < 0 ||
                age > PING_STATS_WINDOW_MS) {

                continue;
            }

            samples++;

            boolean loss =
                    !latencyProbeOk[index];

            if (loss) {
                if (!inLoss) {
                    lossEpisodeCount++;
                }

                inLoss = true;
            } else {
                inLoss = false;
            }

            long value =
                    latencyValues[index];

            if (!loss &&
                value >= 0) {

                latencySuccessful[
                        successCount++] =
                        value;
            }
        }

        /*
         * Джиттер — средний модуль разности соседних
         * успешных проб в хронологическом порядке,
         * считается до сортировки.
         */
        long jitterSum = 0;
        int jitterPairs = 0;

        for (int i = 1; i < successCount; i++) {
            jitterSum +=
                    Math.abs(
                            latencySuccessful[i] -
                            latencySuccessful[i - 1]);
            jitterPairs++;
        }

        lossEpisodes =
                lossEpisodeCount;

        responseSuccessCount =
                successCount;

        if (successCount < 3 ||
            probeNoResponse) {

            responseP50 = NetSnapshot.RESPONSE_UNKNOWN;
            responseP95 = NetSnapshot.RESPONSE_UNKNOWN;
            responseJitter = NetSnapshot.RESPONSE_UNKNOWN;
            return;
        }

        Arrays.sort(
                latencySuccessful,
                0,
                successCount);

        int middle =
                successCount / 2;

        if ((successCount & 1) != 0) {
            responseP50 =
                    latencySuccessful[
                            middle];
        } else {
            long lower =
                    latencySuccessful[
                            middle - 1];

            long upper =
                    latencySuccessful[
                            middle];

            responseP50 =
                    lower +
                    (upper - lower) / 2;
        }

        responseReferenceP50 =
                responseP50;

        int p95Index =
                Math.min(
                        successCount - 1,
                        (int) Math.ceil(
                                successCount * 0.95) - 1);

        responseP95 =
                latencySuccessful[
                        Math.max(0, p95Index)];

        responseJitter =
                jitterPairs > 0
                        ? jitterSum / jitterPairs
                        : NetSnapshot.RESPONSE_UNKNOWN;
    }

    private void addGraphSampleIfNeeded(
            long now,
            boolean rxEnabled,
            boolean txEnabled,
            boolean pingEnabled,
            double rxRate,
            double txRate) {

        /*
         * Оба графика живут на одной 500-мс timeline.
         * WEB result, handoff и marker больше не создают
         * отдельные нижние timestamps между RX/TX slots.
         */
        if (lastGraphSample != 0 &&
            now - lastGraphSample <
                    GRAPH_SAMPLE_MS) {

            return;
        }

        graphTimes[graphPos] = now;
        graphQuality[graphPos] = currentQuality;
        graphNonRateQuality[graphPos] = core.nonRateQuality;
        graphRateEligible[graphPos] = core.rateEligible;

        graphRx[graphPos] =
                rxEnabled
                        ? (displayInternetOff
                                ? 0.0
                                : rxRate)
                        : Double.NaN;

        graphTx[graphPos] =
                txEnabled
                        ? (displayInternetOff
                                ? 0.0
                                : txRate)
                        : Double.NaN;

        boolean measuredPing = false;

        if (!pingEnabled) {
            graphHoldPing =
                    NetSnapshot.RESPONSE_UNKNOWN;
            graphHoldPingAt = 0L;

            graphPing[graphPos] =
                    NetSnapshot.RESPONSE_UNKNOWN;

            graphPingPending = false;
            graphPendingPing =
                    NetSnapshot.RESPONSE_UNKNOWN;
            graphPingBreakPending = false;
            graphNoInternetTransitionPending = false;

        } else {
            if (graphPingBreakPending) {
                /*
                 * Новый путь/сеанс не наследует HOLD
                 * старого TTFB.
                 */
                graphHoldPing =
                        NetSnapshot.RESPONSE_UNKNOWN;
                graphHoldPingAt = 0L;
                graphPingBreakPending = false;
            }

            if (graphPingPending &&
                graphPendingPing >= 0) {

                graphHoldPing =
                        graphPendingPing;
                graphHoldPingAt = now;
                measuredPing = true;

                graphPingPending = false;
                graphPendingPing =
                        NetSnapshot.RESPONSE_UNKNOWN;
            }

            if (graphHoldPing >= 0 &&
                graphHoldPingAt > 0L &&
                now - graphHoldPingAt >
                        PING_STATS_WINDOW_MS) {

                graphHoldPing =
                        NetSnapshot.RESPONSE_UNKNOWN;
                graphHoldPingAt = 0L;
            }

            /*
             * Каждый общий slot содержит display-TTFB:
             * новую реальную WEB-пробу либо HOLD последнего
             * успешного значения. Сам факт измерения хранится
             * отдельно в graphPingMeasured.
             */
            graphPing[graphPos] =
                    graphHoldPing;
        }

        graphPingMeasured[graphPos] =
                measuredPing;

        graphPingFailed[graphPos] =
                pingEnabled &&
                graphWebFailPending;

        graphWebFailPending = false;
        boolean transitionNoSignal =
                graphNoInternetTransitionPending;

        int flowState =
                transitionNoSignal
                        ? NetHistorySnapshot
                                .STABILITY_NO_INTERNET
                        : currentFlowState(
                                rxEnabled ||
                                txEnabled);

        int probeState =
                transitionNoSignal
                        ? NetHistorySnapshot
                                .STABILITY_NO_INTERNET
                        : currentProbeState(
                                pingEnabled);

        graphStability[graphPos] =
                flowState;

        graphProbeState[graphPos] =
                probeState;

        graphStabilityAlpha[graphPos] =
                currentStabilityAlpha(
                        now,
                        flowState);

        graphNoResponse[graphPos] =
                probeState ==
                NetHistorySnapshot.STABILITY_NO_RESPONSE;

        graphNoInternetTransitionPending = false;

        graphPos =
                (graphPos + 1)
                % GRAPH_HISTORY_SIZE;

        if (graphCount <
                GRAPH_HISTORY_SIZE) {

            graphCount++;
        }

        lastGraphSample = now;
    }

    private int countVisibleFlowEpisodes(
            long now,
            int wantedState) {

        int count = 0;
        boolean inEpisode = false;

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];
            long age = now - time;

            boolean active =
                    time != 0L &&
                    age >= 0L &&
                    age <= PING_STATS_WINDOW_MS &&
                    graphStability[index] ==
                            wantedState;

            if (active) {
                if (!inEpisode) {
                    count++;
                }

                inEpisode = true;
            } else {
                inEpisode = false;
            }
        }

        return count;
    }

    private int countVisibleNoNetworkEpisodes(
            long now) {

        int count = 0;
        boolean inEpisode = false;

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];
            long age = now - time;

            boolean active =
                    time != 0L &&
                    age >= 0L &&
                    age <= PING_STATS_WINDOW_MS &&
                    graphProbeState[index] ==
                            NetHistorySnapshot.STABILITY_NO_INTERNET;

            if (active) {
                if (!inEpisode) {
                    count++;
                }

                inEpisode = true;
            } else {
                inEpisode = false;
            }
        }

        if (isInternetOff() &&
            !inEpisode) {

            count++;
        }

        return count;
    }

    private int countVisibleNoResponseEpisodes(
            long now) {

        int count = 0;
        boolean inEpisode = false;

        int start =
                (graphPos -
                 graphCount +
                 GRAPH_HISTORY_SIZE)
                % GRAPH_HISTORY_SIZE;

        for (int i = 0;
             i < graphCount;
             i++) {

            int index =
                    (start + i)
                    % GRAPH_HISTORY_SIZE;

            long time = graphTimes[index];
            long age = now - time;

            boolean active =
                    time != 0L &&
                    age >= 0L &&
                    age <= PING_STATS_WINDOW_MS &&
                    graphNoResponse[index];

            if (active) {
                if (!inEpisode) {
                    count++;
                }

                inEpisode = true;
            } else {
                inEpisode = false;
            }
        }

        /*
         * LOSS может начаться между секундными
         * точками графика. Счётчик должен
         * отреагировать сразу.
         */
        if (probeNoResponse &&
            currentPhysicalTransport >= 0 &&
            !networkRecoveryPending &&
            !inEpisode) {

            count++;
        }

        return count;
    }

    private void resetGraphHistory() {
        graphPos = 0;
        graphCount = 0;
        graphSnapshotIndex = 0;
        lastGraphSample = 0;

        graphPingPending = false;
        graphWebFailPending = false;
        graphPendingPing =
                NetSnapshot.RESPONSE_UNKNOWN;
        graphHoldPing =
                NetSnapshot.RESPONSE_UNKNOWN;
        graphHoldPingAt = 0L;
        graphPingBreakPending = false;
        graphNoInternetTransitionPending = false;

        Arrays.fill(
                graphTimes,
                0L);

        Arrays.fill(
                graphRx,
                Double.NaN);

        Arrays.fill(
                graphTx,
                Double.NaN);

        Arrays.fill(
                graphPing,
                NetSnapshot.RESPONSE_UNKNOWN);

        Arrays.fill(
                graphPingMeasured,
                false);

        Arrays.fill(
                graphPingFailed,
                false);

        Arrays.fill(
                graphStability,
                NetHistorySnapshot.STABILITY_UNKNOWN);

        Arrays.fill(
                graphProbeState,
                NetHistorySnapshot.STABILITY_UNKNOWN);

        Arrays.fill(
                graphStabilityAlpha,
                0);

        Arrays.fill(
                graphNoResponse,
                false);
    }

    private boolean same(
            String a,
            String b) {

        return safe(a).equals(safe(b));
    }

    private String safe(String value) {
        return value == null
                ? ""
                : value;
    }
}
