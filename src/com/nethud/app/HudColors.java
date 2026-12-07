package com.nethud.app;

/** Fixed, opaque HUD text colors; independent of the application theme. */
public final class HudColors {
    public static final int DEFAULT = 0xFFFFFFFF;

    private static final int[] PRESETS = {
            DEFAULT, 0xFF000000, 0xFF808080, 0xFF40C4FF,
            0xFF4CAF50, 0xFFFFEB3B, 0xFFF44336
    };

    private HudColors() {}

    public static int colorAt(int index) {
        return PRESETS[index];
    }

    public static int indexOf(int color) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == color) {
                return i;
            }
        }
        return 0;
    }

    public static int normalize(int color) {
        return colorAt(indexOf(color));
    }
}
