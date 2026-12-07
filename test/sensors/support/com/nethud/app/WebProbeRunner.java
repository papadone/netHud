package com.nethud.app;
import android.os.Handler;
// Probe transport boundary: records starts/cancels and delivers fixture callbacks.
// Does not implement launch policy, result filtering or any monitoring algorithm.
final class WebProbeRunner {
 interface Listener { void onWebProbeResult(long latency,int target,long generation,boolean deadline,boolean reachable,String error); }
 final Listener listener; boolean running; int launches,cancels; long generation; int target;
 WebProbeRunner(Handler h,Listener l) { listener=l; }
 boolean isRunning() { return running; }
 boolean launch(long g,int t) { if(running) return false; running=true; launches++; generation=g; target=t; return true; }
 void cancel() { running=false; cancels++; }
 void deliver(long latency,int target,long generation,boolean deadline,boolean reachable,String error) { running=false; listener.onWebProbeResult(latency,target,generation,deadline,reachable,error); }
}
