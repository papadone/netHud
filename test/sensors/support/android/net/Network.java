package android.net; public final class Network {
 private final long handle; public Network(long h) { handle=h; }
 public long getNetworkHandle() { return handle; }
}
