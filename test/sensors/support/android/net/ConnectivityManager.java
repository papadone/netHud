package android.net;
import android.os.Handler;
public final class ConnectivityManager {
 public static class NetworkCallback {
  public void onAvailable(Network n) {} public void onLost(Network n) {}
  public void onCapabilitiesChanged(Network n,NetworkCapabilities c) {}
  public void onLinkPropertiesChanged(Network n,LinkProperties p) {}
 }
 public int registrations,unregistrations;
 public Network getActiveNetwork() { return null; }
 public NetworkCapabilities getNetworkCapabilities(Network n) { throw new AssertionError("unexpected real network refresh"); }
 public LinkProperties getLinkProperties(Network n) { throw new AssertionError("unexpected real network refresh"); }
 public void registerDefaultNetworkCallback(NetworkCallback c) { registrations++; }
 public void registerNetworkCallback(NetworkRequest r, NetworkCallback c, Handler h) { registrations++; }
 public void unregisterNetworkCallback(NetworkCallback c) { unregistrations++; }
}
