package com.nethud.app; import android.content.Context;
// Preference I/O boundary, never included in an APK. NetMonitor under test is real.
final class NetHudSettings {
 static HudConfig value;
 NetHudSettings(Context c) {}
 HudConfig getConfig() { return value; }
}
