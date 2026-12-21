package com.nethud.app;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** DEV only. This timeline describes this package, never the installer UI. */
final class InstallTimeline {
    private static final long WINDOW_MS = 120_000L;
    private long closestExit;
    private int reason;
    private final long installed;
    private final boolean fresh;

    InstallTimeline(long firstInstall, long update) {
        installed = update;
        fresh = firstInstall > 0 && firstInstall == update;
    }

    void consider(long timestamp, int exitReason) {
        if (fresh || installed <= 0 || timestamp <= 0 ||
                Math.abs(timestamp - installed) > WINDOW_MS) return;
        if (closestExit == 0 || Math.abs(timestamp - installed) < Math.abs(closestExit - installed)) {
            closestExit = timestamp;
            reason = exitReason;
        }
    }

    static long estimateStart(long wall, long elapsed, long processStart) {
        if (processStart <= 0 || processStart > elapsed || wall <= elapsed - processStart) return 0;
        return wall - (elapsed - processStart);
    }

    private static String time(long value) {
        if (value <= 0) return "—";
        return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT).format(new Date(value));
    }

    String describe(boolean ru, int sdk, String version, boolean historyReadable, long processStart) {
        String title = ru ? "Установлено" : "Installed";
        String text = "DEV " + version + "  ·  Android API " + sdk +
                "\n" + title + "  " + time(installed) +
                (ru ? "\nЗапуск процесса ≈ " : "\nProcess start ≈ ") + time(processStart);
        if (fresh) return text + (ru ? "\nПервая установка." : "\nFirst install.");
        if (!historyReadable || installed <= 0)
            return text + (ru ? "\nИстория завершений недоступна." : "\nExit history unavailable.");
        if (closestExit == 0)
            return text + (ru ? "\nНет записи о завершении процесса в пределах ±2 мин от установки."
                              : "\nNo exit recorded within 2 min of installation.");
        text += (ru ? "\nЗавершение процесса  " : "\nProcess exit  ") + time(closestExit) +
                (ru ? "\nКод Android " : "\nAndroid code ") + reason + ". ";
        // REASON_PACKAGE_UPDATED and REASON_PACKAGE_STATE_CHANGE arrived in API 34.
        if (sdk >= 34 && reason == 16)
            return text + (ru ? "Android указал обновление приложения." : "Android reported a package update.");
        if (sdk < 34 && reason == 10)
            return text + (ru ? "Этот код не различает обновление и остановку пользователем."
                              : "This code covers both updates and user stops.");
        return text + (ru ? "Связь с обновлением не установлена." : "A link to the update is unconfirmed.");
    }
}
