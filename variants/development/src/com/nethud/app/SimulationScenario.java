package com.nethud.app;

import android.net.NetworkCapabilities;

/*
 * Только данные SIM-сценариев.
 *
 * Production-классификаторы не знают
 * названий и устройства сценариев.
 */
final class SimulationScenario {

    static final int WEB_OK = 0;
    static final int WEB_FAIL = 1;
    static final int WEB_SILENT = 2;

    static final int DNS_OK = 0;
    static final int DNS_FAIL = 1;
    static final int DNS_SILENT = 2;

    private static final int W =
            NetworkCapabilities.TRANSPORT_WIFI;

    private static final int L =
            NetworkCapabilities.TRANSPORT_CELLULAR;

    private static final int N = -1;

    private static final double M =
            1024.0 * 1024.0;

    private static final double K =
            1024.0;

    private static final long WH = 10001L;
    private static final long LH = 20001L;

    private static Phase p(
            long d,
            int t,
            boolean vpn,
            long h,
            boolean val,
            double rx,
            double tx,
            int web,
            long ttfb,
            int dns,
            long drtt) {

        return new Phase(
                d,
                t,
                vpn,
                h,
                val,
                rx,
                tx,
                web,
                ttfb,
                dns,
                drtt);
    }

    private static Scenario s(
            String id,
            Phase... phases) {

        return new Scenario(
                id,
                phases);
    }

    private static final Scenario[] ALL = {
        /*
         * ===== Сценарии NetHUD_SIMULATION_MODE_TASK =====
         *
         * Проверяют новую цепочку S5:
         * TrafficSnapshot -> ChannelStateClassifier ->
         * ChannelStateStabilizer -> QualityClassifier ->
         * графики.
         *
         * Фазы задают огибающую. Живую текстуру даёт
         * детерминированный шум SimulationSource
         * (splitmix64 от номера такта): каждый прогон
         * воспроизводит одну и ту же последовательность,
         * ГПСЧ со скрытым состоянием нет — §28.4.
         */

        // Идеальная сеть: ровный поток, TTFB ~80 мс,
        // джиттер единицы процентов. Ожидание: BLUE/OK.
        sc(
            "PERFECT_NETWORK",
            pj(60000, W, WH, 8 * M, 300 * K, 80, 18, 0.06, 0.15)
        ),

        // Домашний Wi-Fi: дышащая скорость, заметный
        // джиттер задержки, один скачок TTFB, одна
        // редкая WEB-ошибка. Ожидание: OK, короткий WARNING.
        sc(
            "REAL_HOME_WIFI",
            pj(18000, W, WH, 2600 * K, 200 * K, 220, 32, 0.40, 0.45),
            pj(6000,  W, WH, 2800 * K, 210 * K, 900, 40, 0.35, 0.30),
            p(5000,  W, false, WH, true, 2500 * K, 190 * K, WEB_FAIL, 0, DNS_OK, 30),
            pj(31000, W, WH, 2700 * K, 200 * K, 230, 30, 0.40, 0.45)
        ),

        // Перегруженный Wi-Fi: скорость проседает и рвётся,
        // TTFB уползает за пол и за 2.5 нормы.
        // Ожидание: устойчивый WARNING без FREEZE.
        sc(
            "CONGESTED_WIFI",
            pj(15000, W, WH, 3200 * K, 240 * K, 300, 40, 0.30, 0.35),
            pj(8000,  W, WH, 2300 * K, 195 * K, 1100, 200, 0.45, 0.50),
            pj(22000, W, WH, 2100 * K, 180 * K, 3200, 1100, 0.50, 0.35),
            pj(15000, W, WH, 3000 * K, 230 * K, 500, 60, 0.35, 0.40)
        ),

        // Слабый сигнал: плавное ухудшение, скачущий TTFB
        // на дне, восстановление. Ожидание: OK -> WARNING ->
        // один rate-FREEZE на дне глубокой просадки -> OK.
        sc(
            "WEAK_SIGNAL",
            pj(12000, W, WH, 4 * M, 260 * K, 230, 35, 0.25, 0.30),
            pj(8000,  W, WH, 2400 * K, 200 * K, 600, 100, 0.40, 0.55),
            pj(9000,  W, WH, 1300 * K, 150 * K, 1600, 400, 0.50, 0.60),
            pj(9000,  W, WH, 900 * K, 120 * K, 2900, 1500, 0.55, 0.45),
            pj(8000,  W, WH, 1900 * K, 175 * K, 900, 180, 0.45, 0.55),
            pj(14000, W, WH, 3800 * K, 250 * K, 270, 40, 0.30, 0.35)
        ),

        // Потери качества: скорость держится, TTFB плохой
        // и рваный, WEB-ошибки перемежаются успехами.
        // Ожидание: пульсирующий WARNING, без ERROR/FREEZE.
        sc(
            "PACKET_LOSS",
            pj(12000, W, WH, 5 * M, 300 * K, 1900, 45, 0.20, 0.40),
            p(7000,  W, false, WH, true, 5 * M, 300 * K, WEB_FAIL, 0, DNS_OK, 50),
            pj(7000,  W, WH, 5 * M, 300 * K, 2300, 42, 0.20, 0.35),
            p(7000,  W, false, WH, true, 5 * M, 300 * K, WEB_FAIL, 0, DNS_OK, 55),
            pj(7000,  W, WH, 5 * M, 300 * K, 2100, 45, 0.20, 0.35),
            p(7000,  W, false, WH, true, 5 * M, 300 * K, WEB_FAIL, 0, DNS_OK, 50),
            pj(13000, W, WH, 5 * M, 300 * K, 2000, 42, 0.20, 0.40)
        ),

        // Короткие фризы: три цикла норма -> рост TTFB ->
        // обвал активной скорости -> восстановление.
        // Ожидание: три RED-маркера FREEZE.
        sc(
            "MICRO_FREEZES",
            pj(16000, W, WH, 6 * M, 300 * K, 160, 25, 0.15, 0.25),
            pj(4000,  W, WH, 6 * M, 300 * K, 950, 60, 0.20, 0.30),
            pj(5000,  W, WH, 280 * K, 40 * K, 2600, 320, 0.30, 0.30),
            pj(11000, W, WH, 6 * M, 300 * K, 180, 25, 0.15, 0.25),
            pj(4000,  W, WH, 6 * M, 300 * K, 1000, 70, 0.20, 0.30),
            pj(5000,  W, WH, 260 * K, 40 * K, 2700, 350, 0.30, 0.30),
            pj(11000, W, WH, 6 * M, 300 * K, 170, 25, 0.15, 0.25),
            pj(4000,  W, WH, 6 * M, 300 * K, 900, 65, 0.20, 0.30),
            pj(5000,  W, WH, 270 * K, 40 * K, 2500, 330, 0.30, 0.30),
            pj(15000, W, WH, 6 * M, 300 * K, 160, 25, 0.15, 0.25)
        ),

        // Длительный зависон: поток обваливается до
        // процентов, обе пробы в отказе. Ожидание:
        // длинный RED/FREEZE, восстановление.
        sc(
            "LONG_FREEZE",
            pj(16000, W, WH, 6 * M, 300 * K, 210, 30, 0.15, 0.25),
            p(25000, W, false, WH, true, 300 * K, 30 * K, WEB_FAIL, 0, DNS_FAIL, 0),
            pj(19000, W, WH, 6 * M, 300 * K, 220, 30, 0.15, 0.25)
        ),

        // Смена сети: путь исчез, появился новый.
        // Ожидание: GOLD на разрыве, восстановление на LTE.
        sc(
            "NETWORK_HANDOFF",
            pj(18000, W, WH, 4 * M, 250 * K, 210, 30, 0.30, 0.35),
            p(4000,  N, false, 0L, false, 0, 0, WEB_SILENT, 0, DNS_SILENT, 0),
            pj(28000, L, LH, 3 * M, 220 * K, 380, 60, 0.40, 0.45)
        ),

        // Полное отсутствие сети. Ожидание: GOLD/ERROR
        // весь интервал, чистое восстановление.
        sc(
            "NO_INTERNET",
            pj(10000, W, WH, 2 * M, 180 * K, 260, 35, 0.30, 0.35),
            p(35000, N, false, 0L, false, 0, 0, WEB_SILENT, 0, DNS_SILENT, 0),
            pj(15000, W, WH, 2 * M, 180 * K, 260, 35, 0.30, 0.35)
        ),

        // Телефон в покое: фоновый шум трётся о порог
        // активности, пробы здоровы. Стабилизатор обязан
        // съесть одиночные выбросы. Ожидание: IDLE/OK.
        sc(
            "IDLE_BACKGROUND",
            pj(60000, W, WH, 5 * K, 2 * K, 300, 40, 0.90, 0.35)
        ),

        // Полевая мобильная сеть: рваная скорость, дикий
        // джиттер, единичные потери, короткий обрыв.
        // Ожидание: смесь OK/WARNING, короткий GOLD.
        sc(
            "MOBILE_FIELD_NETWORK",
            pj(10000, L, LH, 2300 * K, 190 * K, 300, 55, 0.55, 0.60),
            pj(6000,  L, LH, 1700 * K, 150 * K, 1200, 200, 0.60, 0.65),
            p(5000,  L, false, LH, true, 1600 * K, 140 * K, WEB_FAIL, 0, DNS_OK, 120),
            pj(7000,  L, LH, 2200 * K, 180 * K, 1800, 260, 0.60, 0.60),
            p(3000,  N, false, 0L, false, 0, 0, WEB_SILENT, 0, DNS_SILENT, 0),
            pj(9000,  L, 20002L, 2000 * K, 170 * K, 800, 130, 0.55, 0.60),
            p(5000,  L, false, 20002L, true, 2300 * K, 185 * K, WEB_FAIL, 0, DNS_OK, 140),
            pj(16000, L, 20002L, 2500 * K, 205 * K, 400, 65, 0.50, 0.55)
        )
    };

    private static Phase pj(
            long d,
            int t,
            long h,
            double rx,
            double tx,
            long ttfb,
            long drtt,
            double rateJitter,
            double latencyJitter) {

        return new Phase(
                d, t, false, h, true,
                rx, tx,
                WEB_OK, ttfb,
                DNS_OK, drtt,
                rateJitter, latencyJitter);
    }

    private static Scenario sc(
            String id,
            Phase... phases) {

        return new Scenario(
                id,
                phases);
    }

    private SimulationScenario() {
    }

    static int count() {
        return ALL.length;
    }

    static String id(
            int i) {

        return get(i).id;
    }

    static String[] names() {
        String[] out =
                new String[ALL.length];

        for (int i = 0;
             i < out.length;
             i++) {

            out[i] =
                    ALL[i].id;
        }

        return out;
    }

    static Phase phaseAt(
            int scenario,
            long elapsed) {

        Scenario s =
                get(scenario);

        long cursor = 0;

        for (Phase p : s.phases) {
            long end =
                    cursor +
                    p.durationMs;

            if (elapsed < end) {
                return p;
            }

            cursor = end;
        }

        return s.phases[
                s.phases.length - 1];
    }

    private static Scenario get(
            int i) {

        return i >= 0 &&
               i < ALL.length
                ? ALL[i]
                : ALL[0];
    }

    static final class Phase {

        final long durationMs;
        final long networkHandle;
        final long webLatencyMs;
        final long dnsLatencyMs;

        final int transport;
        final int webMode;
        final int dnsMode;

        final boolean vpnOn;
        final boolean validated;

        final double rxBps;
        final double txBps;

        /*
         * Амплитуды детерминированного шума поверх
         * огибающей: доля от базового значения.
         * 0 — прежнее кусочно-постоянное поведение.
         */
        final double rateJitter;
        final double latencyJitter;

        Phase(
                long d,
                int t,
                boolean vpn,
                long h,
                boolean val,
                double rx,
                double tx,
                int web,
                long wl,
                int dns,
                long dl) {

            this(
                    d, t, vpn, h, val,
                    rx, tx, web, wl, dns, dl,
                    0.0, 0.0);
        }

        Phase(
                long d,
                int t,
                boolean vpn,
                long h,
                boolean val,
                double rx,
                double tx,
                int web,
                long wl,
                int dns,
                long dl,
                double rj,
                double lj) {

            durationMs = d;
            rateJitter = rj;
            latencyJitter = lj;
            transport = t;
            vpnOn = vpn;
            networkHandle = h;
            validated = val;

            rxBps = rx;
            txBps = tx;

            webMode = web;
            webLatencyMs = wl;

            dnsMode = dns;
            dnsLatencyMs = dl;
        }
    }

    private static final class Scenario {

        final String id;
        final Phase[] phases;

        Scenario(
                String id,
                Phase[] phases) {

            this.id = id;
            this.phases = phases;
        }
    }
}
