package android.os;
import java.util.*;
// Queues only: no threads and no automatic execution of callbacks.
public final class Handler {
 public final Map<Runnable,Long> queued = new HashMap<>();
 public Handler(Looper looper) {}
 public boolean post(Runnable r) { queued.put(r,0L); return true; }
 public boolean postDelayed(Runnable r,long delay) { queued.put(r,delay); return true; }
 public void removeCallbacksAndMessages(Object token) { if (token != null) throw new AssertionError(); queued.clear(); }
 public void removeCallbacks(Runnable r) { queued.remove(r); }
}
