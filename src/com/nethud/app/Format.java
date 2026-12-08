package com.nethud.app;

public final class Format {

    private static final String[] LARGE_BYTE_UNITS = {" B/s", " KB/s", " MB/s", " GB/s"};
    private static final String[] LARGE_BIT_UNITS = {" b/s", " Kb/s", " Mb/s", " Gb/s"};

    /** Display-only decimal scale for the two large speed counters. */
    public static String largeRate(double bytesPerSecond, boolean bits) {
        if (Double.isNaN(bytesPerSecond) || bytesPerSecond < 0) return "--";
        if (!Double.isFinite(bytesPerSecond)) return "OVER";
        java.math.BigDecimal amount = java.math.BigDecimal.valueOf(bytesPerSecond);
        if (bits) amount = amount.multiply(java.math.BigDecimal.valueOf(8));
        java.math.BigDecimal thousand = java.math.BigDecimal.valueOf(1000);
        int unit = 0;
        while (unit < 3 && amount.compareTo(thousand) >= 0) {
            amount = amount.divide(thousand);
            unit++;
        }
        java.math.BigDecimal rounded = amount.setScale(unit == 0 ? 0 : 1,
                java.math.RoundingMode.HALF_UP);
        if (unit < 3 && rounded.compareTo(thousand) >= 0) {
            unit++;
            rounded = amount.divide(thousand).setScale(1, java.math.RoundingMode.HALF_UP);
        }
        String number = rounded.stripTrailingZeros().toPlainString();
        return (number.length() > 5 ? "OVER" : number) +
                (bits ? LARGE_BIT_UNITS : LARGE_BYTE_UNITS)[unit];
    }

    private static final String[] HUD_BYTES = {"B", "KB", "MB", "GB"};
    private static final String[] HUD_BITS = {"b", "Kb", "Mb", "Gb"};

    static String hudRate(double bytesPerSecond, boolean bits) {
        if (Double.isNaN(bytesPerSecond) || bytesPerSecond < 0) return "--";
        if (!Double.isFinite(bytesPerSecond)) return "OVER";
        double amount = bits ? bytesPerSecond * 8 : bytesPerSecond;
        String[] units = bits ? HUD_BITS : HUD_BYTES;
        if (amount < 999.5) return Math.round(amount) + units[0];
        if (amount >= 100_000_000_000_000d) return "OVER" + units[3];

        // Promote when rounding to the current precision would produce 1000.
        int unit = amount < 999_950 ? 1 : amount < 999_950_000 ? 2 : 3;
        long step = unit == 1 ? 100 : unit == 2 ? 100_000 : 100_000_000;
        long tenths = ((long) amount + step / 2) / step;
        long whole = tenths / 10;
        long fraction = tenths % 10;
        if (fraction == 0 && whole < 100_000) return whole + units[unit];
        if (fraction != 0 && whole < 1000) return whole + "." + fraction + units[unit];
        return "OVER" + units[unit];
    }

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
