package android.net; public final class NetworkCapabilities {
 public static final int TRANSPORT_CELLULAR=0, TRANSPORT_WIFI=1, TRANSPORT_ETHERNET=3, TRANSPORT_VPN=4, TRANSPORT_USB=8;
 public static final int NET_CAPABILITY_INTERNET=12, NET_CAPABILITY_VALIDATED=16, NET_CAPABILITY_NOT_VPN=15, NET_CAPABILITY_NOT_SUSPENDED=21;
 public int transport=TRANSPORT_WIFI;
 public boolean hasTransport(int t) { return transport==t; }
 public boolean hasCapability(int c) { return true; }
}
