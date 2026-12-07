package android.content;
import android.net.ConnectivityManager; import android.os.PowerManager;
public class Context {
 public static final String CONNECTIVITY_SERVICE="connectivity",TELEPHONY_SERVICE="phone",POWER_SERVICE="power";
 public final ConnectivityManager connectivity = new ConnectivityManager();
 public final PowerManager power = new PowerManager();
 public Context getApplicationContext() { return this; }
 public Object getSystemService(String key) { return key.equals(CONNECTIVITY_SERVICE)?connectivity:key.equals(POWER_SERVICE)?power:null; }
 public void unregisterReceiver(Object receiver) {}
}
