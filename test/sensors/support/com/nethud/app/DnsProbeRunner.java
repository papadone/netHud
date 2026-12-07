package com.nethud.app;
import android.os.Handler;
// Probe transport boundary: records starts/cancels and delivers fixture callbacks.
// Does not implement launch policy, result filtering or any monitoring algorithm.
final class DnsProbeRunner {
 interface Listener { void onDnsProbeResult(long latency,int target,long generation,boolean deadline); }
 final Listener listener; boolean running; int launches,cancels; long generation; int target;
 DnsProbeRunner(Handler h,Listener l) { listener=l; }
 boolean isRunning() { return running; }
 boolean launch(long g,int t) { if(running) return false; running=true; launches++; generation=g; target=t; return true; }
 void cancel() { running=false; cancels++; }
 void deliver(long latency,int target,long generation,boolean deadline) { running=false; listener.onDnsProbeResult(latency,target,generation,deadline); }
}
