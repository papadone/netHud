package com.nethud.app;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

final class DnsProbeRunner
        implements DnsProbe.Listener {

    private static final long HARD_DEADLINE_MS =
            5_000L;

    interface Listener {
        void onDnsProbeResult(
                long latency,
                int targetIndex,
                long generation,
                boolean deadline);
    }

    private final Handler mainHandler;
    private final Listener listener;

    private HandlerThread workerThread;
    private Handler workerHandler;

    private DnsProbe activeProbe;

    private volatile long activeAttemptId;
    private int activeTargetIndex = -1;
    private long activeGeneration;

    private long nextAttemptId;
    private boolean running;

    private final Runnable deadline =
            this::handleDeadline;

    DnsProbeRunner(
            Handler mainHandler,
            Listener listener) {

        this.mainHandler = mainHandler;
        this.listener = listener;
    }

    boolean isRunning() {
        return running;
    }

    boolean launch(
            long generation,
            int targetIndex) {

        if (running ||
            targetIndex < 0 ||
            targetIndex >=
                    DnsProbe.targetCount()) {

            return false;
        }

        long attemptId =
                ++nextAttemptId;

        DnsProbe probe =
                new DnsProbe(
                        this,
                        generation,
                        targetIndex,
                        attemptId);

        running = true;

        activeProbe = probe;
        activeAttemptId = attemptId;
        activeTargetIndex = targetIndex;
        activeGeneration = generation;

        mainHandler.removeCallbacks(
                deadline);

        mainHandler.postDelayed(
                deadline,
                HARD_DEADLINE_MS);

        if (workerThread == null) startWorker();
        workerHandler.post(probe);

        return true;
    }

    void cancel() {
        if (!running) {
            quitWorker();
            return;
        }

        mainHandler.removeCallbacks(
                deadline);

        DnsProbe probe =
                activeProbe;

        clearActive();

        if (probe != null) {
            probe.cancel();
        }

        quitWorker();
    }

    @Override
    public synchronized void onDnsProbeResult(
            long latency,
            int targetIndex,
            long generation,
            long attemptId) {

        if (attemptId != activeAttemptId) return;
        mainHandler.post(
                () -> acceptResult(
                        latency,
                        targetIndex,
                        generation,
                        attemptId));
    }

    private void acceptResult(
            long latency,
            int targetIndex,
            long generation,
            long attemptId) {

        if (!running ||
            attemptId != activeAttemptId ||
            targetIndex != activeTargetIndex ||
            generation != activeGeneration) {

            return;
        }

        mainHandler.removeCallbacks(
                deadline);

        clearActive();

        listener.onDnsProbeResult(
                latency,
                targetIndex,
                generation,
                false);
    }

    private void handleDeadline() {
        if (!running) {
            return;
        }

        int targetIndex =
                activeTargetIndex;

        long generation =
                activeGeneration;

        DnsProbe probe =
                activeProbe;

        clearActive();

        if (probe != null) {
            probe.cancel();
        }

        quitWorker();

        listener.onDnsProbeResult(
                NetSnapshot.RESPONSE_LOSS,
                targetIndex,
                generation,
                true);
    }

    private synchronized void clearActive() {
        running = false;
        activeProbe = null;

        activeAttemptId = 0L;
        activeTargetIndex = -1;
        activeGeneration = 0L;
    }

    private void startWorker() {
        HandlerThread thread =
                new HandlerThread(
                        "NetHUD-DnsProbe",
                        Process.THREAD_PRIORITY_BACKGROUND);

        thread.start();

        workerThread = thread;

        workerHandler =
                new Handler(
                        thread.getLooper());
    }

    private void quitWorker() {
        HandlerThread oldThread =
                workerThread;

        if (oldThread != null) {
            oldThread.quit();
        }

        workerThread = null;
        workerHandler = null;
    }
}
