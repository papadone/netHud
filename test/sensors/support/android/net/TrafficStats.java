package android.net; import android.os.SystemClock;
public final class TrafficStats {
 public static final long UNSUPPORTED=-1L;
 public static long getRxBytes(String iface) { return SystemClock.now*1024L; }
 public static long getTxBytes(String iface) { return SystemClock.now*512L; }
}
