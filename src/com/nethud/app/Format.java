package com.nethud.app;

public final class Format {

    public static final int STYLE_FULL = 0;
    public static final int STYLE_COMPACT = 1;
    public static final int STYLE_AXIS = 2;

    private Format() {
    }

    public static String rate(
            double bytesPerSecond,
            int style) {

        if (style == STYLE_FULL) {
            if (bytesPerSecond >= 1_000_000) {
                return fixed(
                        bytesPerSecond / 1_000_000.0,
                        2,
                        " MB/s");
            }

            if (bytesPerSecond >= 1_000) {
                return fixed(
                        bytesPerSecond / 1_000.0,
                        1,
                        " KB/s");
            }

            return fixed(
                    bytesPerSecond,
                    0,
                    " B/s");
        }

        if (style == STYLE_COMPACT) {
            if (bytesPerSecond >= 1_000_000_000) {
                return fixed(
                        bytesPerSecond / 1_000_000_000.0,
                        1,
                        "G");
            }

            if (bytesPerSecond >= 100_000_000) {
                return fixed(
                        bytesPerSecond / 1_000_000.0,
                        0,
                        "M");
            }

            if (bytesPerSecond >= 1_000_000) {
                return fixed(
                        bytesPerSecond / 1_000_000.0,
                        1,
                        "M");
            }

            if (bytesPerSecond >= 100_000) {
                return fixed(
                        bytesPerSecond / 1_000.0,
                        0,
                        "K");
            }

            if (bytesPerSecond >= 1_000) {
                return fixed(
                        bytesPerSecond / 1_000.0,
                        1,
                        "K");
            }

            return fixed(
                    bytesPerSecond,
                    0,
                    "B");
        }

        if (bytesPerSecond >= 1_000_000.0) {
            return fixed(
                    bytesPerSecond / 1_000_000.0,
                    1,
                    "M");
        }

        if (bytesPerSecond >= 1_000.0) {
            return fixed(
                    bytesPerSecond / 1_000.0,
                    0,
                    "K");
        }

        return fixed(
                bytesPerSecond,
                0,
                "");
    }

    public static String latency(
            long value,
            boolean compact) {

        if (value == NetSnapshot.RESPONSE_UNKNOWN) {
            return "--";
        }

        if (value < 0) {
            return "LOSS";
        }

        return value + (compact ? "ms" : " ms");
    }

    public static String count(long count) {
        if (count < 0) {
            return "--";
        }

        long mod100 = count % 100;
        long mod10 = count % 10;

        if (mod100 >= 11 && mod100 <= 14) {
            return count + " раз";
        }

        if (mod10 == 1) {
            return count + " раз";
        }

        if (mod10 >= 2 && mod10 <= 4) {
            return count + " раза";
        }

        return count + " раз";
    }

    public static String duration(long milliseconds) {
        long seconds =
                Math.max(0L, milliseconds) / 1000L;

        long minutes =
                seconds / 60L;

        long remainder =
                seconds % 60L;

        return minutes +
                ":" +
                (remainder < 10L ? "0" : "") +
                remainder;
    }

    private static String fixed(
            double value,
            int decimals,
            String suffix) {

        if (!Double.isFinite(value)) {
            return Double.toString(value) +
                    suffix;
        }

        if (decimals <= 0) {
            return Math.round(value) +
                    suffix;
        }

        long factor =
                decimals == 1
                        ? 10L
                        : 100L;

        long scaled =
                Math.round(
                        value * factor);

        boolean negative =
                scaled < 0L;

        long absolute =
                Math.abs(scaled);

        long whole =
                absolute / factor;

        long fraction =
                absolute % factor;

        String sign =
                negative ? "-" : "";

        if (decimals == 1) {
            return sign +
                    whole +
                    "." +
                    fraction +
                    suffix;
        }

        return sign +
                whole +
                "." +
                (fraction < 10L ? "0" : "") +
                fraction +
                suffix;
    }
}
