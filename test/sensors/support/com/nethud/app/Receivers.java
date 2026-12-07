package com.nethud.app; import android.content.Context; import android.os.PowerManager;
final class Receivers {
 static boolean isScreenInteractive(PowerManager p) { return p.interactive; }
 static void registerScreen(Context c,ScreenStateReceiver r) {}
}
