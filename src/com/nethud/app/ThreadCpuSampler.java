package com.nethud.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/*
 * Раскладка процессорного времени процесса:
 * по ядрам (кто где исполнялся) и по потокам
 * (интерфейс / пробы / прочее).
 *
 * Источник — /proc/self/task/N/stat:
 * поля 14 (utime) и 15 (stime) в джиффи,
 * поле 39 — ядро последнего исполнения.
 * Дельта между границами окна нагрузки даёт
 * честное «куда уходит лимит».
 *
 * Стоимость самого сэмплера — десяток коротких
 * чтений на границе окна, не на каждом такте.
 */
final class ThreadCpuSampler {

    static final class Slice {
        final long totalMs;
        final long[] perCoreMs;
        final long mainMs;
        final long probeMs;
        final long otherMs;

        Slice(
                long totalMs,
                long[] perCoreMs,
                long mainMs,
                long probeMs,
                long otherMs) {

            this.totalMs = totalMs;
            this.perCoreMs = perCoreMs;
            this.mainMs = mainMs;
            this.probeMs = probeMs;
            this.otherMs = otherMs;
        }
    }

    private static final long JIFFY_MS = 10L;

    /*
     * Базлайн окна: tid -> накопленные джиффи.
     */
    static Map<Integer, Long> baseline() {
        Map<Integer, Long> map = new HashMap<>();

        File[] tasks =
                new File("/proc/self/task")
                        .listFiles();

        if (tasks == null) {
            return map;
        }

        for (File task : tasks) {
            int tid = parseInt(task.getName());

            if (tid <= 0) {
                continue;
            }

            long[] stat = readStat(tid);

            if (stat != null) {
                map.put(tid, stat[0]);
            }
        }

        return map;
    }

    /*
     * Дельта от базлайна к текущему моменту.
     * Потоки, умершие внутри окна, теряются —
     * для целей полевой раскладки это допустимо.
     */
    static Slice sliceSince(
            Map<Integer, Long> baseline) {

        int cores =
                Math.max(
                        1,
                        Runtime.getRuntime()
                                .availableProcessors());

        long[] perCore = new long[cores];

        long total = 0L;
        long main = 0L;
        long probe = 0L;
        long other = 0L;

        int mainTid =
                android.os.Process.myPid();

        File[] tasks =
                new File("/proc/self/task")
                        .listFiles();

        if (tasks == null) {
            return new Slice(
                    0L, perCore, 0L, 0L, 0L);
        }

        for (File task : tasks) {
            int tid = parseInt(task.getName());

            if (tid <= 0) {
                continue;
            }

            long[] stat = readStat(tid);

            if (stat == null) {
                continue;
            }

            Long base =
                    baseline != null
                            ? baseline.get(tid)
                            : null;

            long deltaJiffies =
                    stat[0] -
                    (base != null ? base : 0L);

            if (deltaJiffies <= 0L) {
                continue;
            }

            long ms = deltaJiffies * JIFFY_MS;

            total += ms;

            int core = (int) stat[1];

            if (core >= 0 && core < cores) {
                perCore[core] += ms;
            }

            if (tid == mainTid ||
                isRenderThread(tid)) {
                main += ms;
            } else if (isProbeThread(tid)) {
                probe += ms;
            } else {
                other += ms;
            }
        }

        return new Slice(
                total, perCore, main, probe, other);
    }

    private static boolean isRenderThread(int tid) {
        return "RenderThread".equals(threadName(tid));
    }

    private static String threadName(int tid) {
        try {
            return new String(
                    Files.readAllBytes(
                            new File(
                                    "/proc/self/task/"
                                    + tid
                                    + "/comm")
                                    .toPath()),
                    StandardCharsets.UTF_8)
                    .trim();
        } catch (Exception e) {
            return "";
        }
    }

    /*
     * Полный снимок для секундного кольца:
     * tid -> [джиффи, ядро].
     */
    static Map<Integer, long[]> fullSnapshot() {
        Map<Integer, long[]> map = new HashMap<>();

        File[] tasks =
                new File("/proc/self/task")
                        .listFiles();

        if (tasks == null) {
            return map;
        }

        for (File task : tasks) {
            int tid = parseInt(task.getName());

            if (tid <= 0) {
                continue;
            }

            long[] stat = readStat(tid);

            if (stat != null) {
                map.put(tid, stat);
            }
        }

        return map;
    }

    /*
     * Дельта между снимками: [суммарные мс,
     * мс самого горячего ядра].
     */
    static long[] deltaSummary(
            Map<Integer, long[]> previous,
            Map<Integer, long[]> current,
            int cores) {

        long total = 0L;
        long[] perCore = new long[Math.max(1, cores)];

        for (Map.Entry<Integer, long[]> entry :
                current.entrySet()) {

            long[] prev =
                    previous != null
                            ? previous.get(entry.getKey())
                            : null;

            long deltaJiffies =
                    entry.getValue()[0] -
                    (prev != null ? prev[0] : 0L);

            if (deltaJiffies <= 0L) {
                continue;
            }

            long ms = deltaJiffies * JIFFY_MS;
            total += ms;

            int core = (int) entry.getValue()[1];

            if (core >= 0 && core < perCore.length) {
                perCore[core] += ms;
            }
        }

        long top = 0L;

        for (long coreMs : perCore) {
            if (coreMs > top) {
                top = coreMs;
            }
        }

        return new long[] { total, top };
    }

    private static boolean isProbeThread(int tid) {
        try {
            String name = threadName(tid);

            return name.contains("robe") ||
                    name.contains("Dns") ||
                    name.contains("dns") ||
                    name.contains("Web") ||
                    name.contains("OkHttp") ||
                    name.contains("Network");

        } catch (Exception e) {
            return false;
        }
    }

    /*
     * [0] = utime+stime в джиффи, [1] = ядро.
     */
    private static long[] readStat(int tid) {
        try {
            String stat =
                    new String(
                            Files.readAllBytes(
                                    new File(
                                            "/proc/self/task/"
                                            + tid
                                            + "/stat")
                                            .toPath()),
                            StandardCharsets.UTF_8);

            int comm = stat.lastIndexOf(')');

            if (comm < 0) {
                return null;
            }

            String[] fields =
                    stat.substring(comm + 2)
                            .trim()
                            .split(" ");

            if (fields.length < 37) {
                return null;
            }

            long utime =
                    Long.parseLong(fields[11]);

            long stime =
                    Long.parseLong(fields[12]);

            long core =
                    Long.parseLong(fields[36]);

            return new long[] {
                    utime + stime,
                    core
            };

        } catch (Exception e) {
            return null;
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
