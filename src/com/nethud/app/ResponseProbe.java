package com.nethud.app;

import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.OsConstants;
import android.util.Log;

import java.net.URL;

import javax.net.ssl.HttpsURLConnection;

public final class ResponseProbe implements Runnable {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 5000;

    private static final String[] TARGETS = {
            "https://www.google.com/generate_204",
            "https://cp.cloudflare.com/generate_204",
            "https://detectportal.firefox.com/success.txt"
    };

    private final LatencyListener owner;
    private final long generation;
    private final int targetIndex;
    private final long attemptId;

    private volatile HttpsURLConnection activeConnection;
    private volatile boolean cancelled;

    public ResponseProbe(
            LatencyListener owner,
            long generation,
            int targetIndex,
            long attemptId) {

        this.owner = owner;
        this.generation = generation;
        this.targetIndex = targetIndex;
        this.attemptId = attemptId;
    }

    public void cancel() {
        cancelled = true;

        HttpsURLConnection connection =
                activeConnection;

        if (connection != null) {
            connection.disconnect();
        }
    }

    public static int targetCount() {
        return TARGETS.length;
    }

    static String targetLabel(int index) {
        if (index < 0 ||
            index >= TARGETS.length) {

            return "unknown";
        }

        return TARGETS[index];
    }

    @Override
    public void run() {
        if (cancelled) return;
        long responseLatency = NetSnapshot.RESPONSE_LOSS;
        boolean pathReachable = false;
        String errorClass = null;
        HttpsURLConnection connection = null;

        try {
            URL url =
                    new URL(TARGETS[targetIndex]);

            connection =
                    (HttpsURLConnection)
                            url.openConnection();

            activeConnection = connection;

            if (cancelled) return;
            connection.setConnectTimeout(
                    CONNECT_TIMEOUT_MS);

            connection.setReadTimeout(
                    READ_TIMEOUT_MS);

            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");

            connection.setRequestProperty(
                    "Cache-Control",
                    "no-cache");

            connection.setRequestProperty(
                    "Connection",
                    "close");

            long start =
                    SystemClock.elapsedRealtime();

            if (cancelled) return;
            int responseCode =
                    connection.getResponseCode();

            long end =
                    SystemClock.elapsedRealtime();

            // Любой реальный HTTP-ответ означает,
            // что удалённый HTTPS-сервер ответил.
            if (responseCode > 0) {
                responseLatency = end - start;
                pathReachable = true;
            }

        } catch (Exception e) {
            if (!cancelled) {
                Log.w(
                        "NetHUD",
                        "Ошибка проверки доступности сервиса",
                        e);
            }

            responseLatency = NetSnapshot.RESPONSE_LOSS;
            pathReachable = isConnectionRefused(e);
            errorClass = pathReachable
                    ? "CONNECT_REFUSED"
                    : e.getClass().getSimpleName();

        } finally {
            activeConnection = null;

            if (connection != null) {
                connection.disconnect();
            }
        }

        if (!cancelled) {
            owner.updatePing(
                    responseLatency,
                    targetIndex,
                    generation,
                    attemptId,
                    pathReachable,
                    errorClass);
        }
    }

    private static boolean isConnectionRefused(
            Throwable error) {

        Throwable current = error;

        while (current != null) {
            if (current instanceof ErrnoException) {
                ErrnoException errno =
                        (ErrnoException) current;

                if (errno.errno ==
                        OsConstants.ECONNREFUSED) {

                    return true;
                }
            }

            current = current.getCause();
        }

        return false;
    }
}
