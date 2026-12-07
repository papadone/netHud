package com.nethud.app;

import android.content.Context;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.SystemClock;
import java.lang.reflect.*;

/** Executes the unchanged production NetMonitor class, not an extracted replay.
 * Only Android services/clock/preferences/probe transport are fixture boundaries.
 * All launch policies, callbacks, history, path transitions and core decisions are real.
 */
public final class SensorSuite {
    private static int checks, failures;
    private static final long UNKNOWN = NetSnapshot.RESPONSE_UNKNOWN;
    private static final int WIFI = NetworkCapabilities.TRANSPORT_WIFI;
    private static final int CELL = NetworkCapabilities.TRANSPORT_CELLULAR;
    private static void check(String name, boolean ok) {
        checks++; if (!ok) failures++;
        System.out.println((ok ? "PASS " : "FAIL ")+name);
    }
    private static Field field(Object obj, String name) throws Exception {
        Field f=(obj instanceof Class ? (Class<?>)obj : obj.getClass()).getDeclaredField(name);
        f.setAccessible(true); return f;
    }
    private static Object get(Object obj,String name) throws Exception { return field(obj,name).get(obj instanceof Class?null:obj); }
    private static void set(Object obj,String name,Object value) throws Exception { field(obj,name).set(obj instanceof Class?null:obj,value); }
    private static long number(Object obj,String name) throws Exception { return ((Number)get(obj,name)).longValue(); }
    private static boolean flag(Object obj,String name) throws Exception { return (Boolean)get(obj,name); }
    private static Object call(Object obj,String name,Object... args) throws Exception {
        for (Method m:obj.getClass().getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount()==args.length) {
                m.setAccessible(true);
                try { return m.invoke(obj,args); }
                catch (InvocationTargetException e) { throw new RuntimeException(name,e.getCause()); }
            }
        }
        throw new NoSuchMethodException(name);
    }
    private static HudConfig display(int bits) {
        return new HudConfig(true,(bits&1)!=0,(bits&2)!=0,(bits&4)!=0,12,0,0,0,0);
    }
    private static final class Feed implements AutoCloseable {
        final Context context=new Context();
        final NetMonitor monitor;
        final WebProbeRunner web;
        final DnsProbeRunner dns;
        final MonitoringCore core;
        Feed(int bits) throws Exception {
            SystemClock.now=100000;
            NetHudSettings.value=display(bits);
            Constructor<NetMonitor> ctor=NetMonitor.class.getDeclaredConstructor(Context.class);
            ctor.setAccessible(true); monitor=ctor.newInstance(context);
            set(NetMonitor.class,"instance",monitor); set(NetMonitor.class,"users",1);
            call(monitor,"start");
            web=(WebProbeRunner)get(monitor,"webProbeRunner");
            dns=(DnsProbeRunner)get(monitor,"dnsProbeRunner");
            core=(MonitoringCore)get(monitor,"core");
            path(1,true,WIFI,"wlan0",false,null);
            set(monitor,"lastPhysicalIface","wlan0");
        }
        void path(long handle,boolean validated,int transport,String iface,boolean vpn,String vpnIface) throws Exception {
            SystemClock.now+=500;
            call(monitor,"applyNetworkState",SystemClock.now,handle,validated,transport,iface,vpn,vpnIface,"",false);
        }
        long generation() throws Exception { return number(monitor,"networkGeneration"); }
        void tick() { SystemClock.now+=500; monitor.run(); }
        void toggle(int bits) throws Exception { NetHudSettings.value=display(bits); call(monitor,"onSettingsChanged"); }
        void web(long latency) throws Exception {
            SystemClock.now+=100;
            web.deliver(latency,0,generation(),false,true,"");
        }
        void dns(long latency) throws Exception {
            SystemClock.now+=10;
            dns.deliver(latency,0,generation(),false);
        }
        void warm() throws Exception {
            // getGraphHistory intentionally returns EMPTY before any real slot.
            // Seed that slot through production run(), not by inventing a snapshot.
            if (number(monitor,"graphCount")==0) tick();
            core.dnsBaseline.observe(40); core.ttfbBaseline.observe(400);
            set(monitor,"responseReferenceP50",400L); set(monitor,"responseP50",400L);
            set(monitor,"latencyCount",3);
        }
        public void close() throws Exception {
            call(monitor,"stop"); set(NetMonitor.class,"instance",null); set(NetMonitor.class,"users",0);
        }
    }
    private static void displayIndependence() throws Exception {
        for(int bits=0;bits<8;bits++) {
            String id="NH-006 initial HUD mask="+bits;
            try(Feed f=new Feed(bits)) {
                long generation=f.generation(); int cancels=f.web.cancels;
                f.core.window.addPhysicalSample(SystemClock.now-500,1,1);
                f.tick();
                check(id+" no extra generation",f.generation()==generation);
                check(id+" no probe cancellation",f.web.cancels==cancels);
                check(id+" rate history retained",number(f.core.window,"physicalCount")==2);
                check(id+" WEB launched",f.web.launches==1);
                set(f.monitor,"nextDnsLaunchAt",SystemClock.now);
                call(f.monitor,"launchDnsIfNeeded",SystemClock.now,true);
                check(id+" DNS launched",f.dns.launches==1);
                f.dns(37); f.web(80);
                check(id+" DNS callback accepted",number(f.monitor,"dnsNow")==37);
                check(id+" WEB callback accepted",number(f.monitor,"responseNow")==80 && number(f.monitor,"latencyCount")==1);
                f.tick();
                check(id+" measurements reach snapshot",f.monitor.getSnapshot().dnsNow==37 && f.monitor.getSnapshot().responseNow==80);
                long before=f.generation(); int histories=(int)number(f.monitor,"latencyCount");
                set(f.monitor,"trafficActiveUntil",SystemClock.now+10000);
                set(f.monitor,"lastPingLaunch",SystemClock.now-1000);
                call(f.monitor,"launchPingIfNeeded",SystemClock.now);
                int starts=f.web.launches; int stopped=f.web.cancels;
                f.toggle(bits^7);
                check(id+" toggle preserves inflight",f.web.running && f.web.cancels==stopped && f.generation()==before);
                f.web(90); f.dns(42);
                check(id+" inflight result after toggle accepted",number(f.monitor,"latencyCount")==histories+1 && number(f.monitor,"dnsNow")==42);
                f.tick();
                check(id+" toggle retains history and generation",number(f.monitor,"latencyCount")==histories+1 && f.generation()==before && f.web.launches==starts);
            }
        }
    }
    private static void sensorGuards() throws Exception {
        try(Feed f=new Feed(0)) {
            set(f.monitor,"lastPingLaunch",SystemClock.now);
            set(f.monitor,"trafficActiveUntil",0L);
            call(f.monitor,"launchPingIfNeeded",SystemClock.now+3999);
            check("NH-006 idle WEB not before 4000ms",f.web.launches==0);
            call(f.monitor,"launchPingIfNeeded",SystemClock.now+4000);
            check("NH-006 idle WEB due at 4000ms",f.web.launches==1);
            call(f.monitor,"launchPingIfNeeded",SystemClock.now+8000);
            check("NH-006 one WEB inflight",f.web.launches==1);
            f.web.running=false;
            set(f.monitor,"lastPingLaunch",SystemClock.now);
            set(f.monitor,"trafficActiveUntil",SystemClock.now+10000);
            call(f.monitor,"launchPingIfNeeded",SystemClock.now+999);
            check("NH-006 active WEB not before 1000ms",f.web.launches==1);
            call(f.monitor,"launchPingIfNeeded",SystemClock.now+1000);
            check("NH-006 active WEB due at 1000ms",f.web.launches==2);
            for(boolean active:new boolean[]{false,true}) {
                set(f.monitor,"trafficActiveUntil",active?SystemClock.now+10000:0L);
                call(f.monitor,"scheduleNextDnsProbe",SystemClock.now);
                long delay=number(f.monitor,"nextDnsLaunchAt")-SystemClock.now;
                check("NH-006 DNS interval active="+active,delay>=(active?3000:7000) && delay<=(active?5000:10000));
            }
            f.dns(50); f.web(100);
            long n=number(f.monitor,"latencyCount");
            f.dns.deliver(999,0,f.generation()-1,false);
            f.web.deliver(999,0,f.generation()-1,false,true,"");
            check("NH-006 old generation rejected with HUD off",number(f.monitor,"dnsNow")==50 && number(f.monitor,"latencyCount")==n);
            f.dns.deliver(999,-1,f.generation(),false);
            f.web.deliver(999,-1,f.generation(),false,true,"");
            check("NH-006 invalid target rejected",number(f.monitor,"dnsNow")==50 && number(f.monitor,"latencyCount")==n);
            f.dns.deliver(NetSnapshot.RESPONSE_LOSS,0,f.generation(),true);
            f.web.deliver(NetSnapshot.RESPONSE_LOSS,0,f.generation(),true,true,"timeout");
            check("NH-006 failure/deadline accepted",number(f.monitor,"dnsNow")==NetSnapshot.RESPONSE_LOSS && number(f.monitor,"latencyCount")==n+1);
            f.monitor.onScreenStateChanged(false);
            check("NH-006 screen off stops active work",!flag(f.monitor,"activeWork"));
            f.dns.deliver(777,0,f.generation(),false);
            f.web.deliver(777,0,f.generation(),false,true,"");
            check("NH-006 dormant callbacks rejected",number(f.monitor,"dnsNow")!=777 && number(f.monitor,"responseNow")!=777);
            f.monitor.onScreenStateChanged(true);
            check("NH-006 screen on with consumer resumes",flag(f.monitor,"activeWork"));
            set(f.monitor,"networkDirty",false);
            call(f.monitor,"onNoUsers");
            Handler h=(Handler)get(f.monitor,"handler");
            check("NH-006 retention remains 60000ms",h.queued.get((Runnable)get(f.monitor,"retentionTimeout"))==60000L);
            set(NetMonitor.class,"users",0);
            call(f.monitor,"finishRetention");
            check("NH-006 retention expiry stops monitor",!flag(f.monitor,"running") && !flag(f.monitor,"activeWork"));
        }
    }
    private static void transition(String id,long handle,int transport,String iface,boolean vpn,String vpnIface) throws Exception {
        try(Feed f=new Feed(7)) {
            f.warm(); long old=f.generation(); int cancels=f.web.cancels;
            if(id.equals("VPN disconnect")) f.path(1,true,WIFI,"wlan0",true,"tun0");
            if(id.equals("VPN interface")) f.path(1,true,WIFI,"wlan0",true,"tun0");
            f.warm(); old=f.generation(); cancels=f.web.cancels;
            f.path(handle,true,transport,iface,vpn,vpnIface);
            check("NH-007 "+id+" resets DNS baseline",f.core.dnsBaseline.value()<0);
            check("NH-007 "+id+" resets TTFB baseline",f.core.ttfbBaseline.value()<0);
            check("NH-007 "+id+" invalidates generation/history",f.generation()==old+1 && number(f.monitor,"latencyCount")==0);
            check("NH-007 "+id+" cancels old attempts",f.web.cancels==cancels+1);
            check("NH-007 "+id+" preserves graph reference",number(f.monitor,"responseReferenceP50")==400 && f.monitor.getGraphHistory().pingReference==400 && f.monitor.getGraphHistory().pingMedian==UNKNOWN);
            if(transport>=0) {
                f.dns(170); f.web(900);
                // Avoid a separate physical-interface reset: this is the first
                // decision on the just-applied path, whose production transition is under test.
                set(f.monitor,"lastPhysicalIface",iface==null?"":iface);
                f.tick();
                check("NH-007 "+id+" learns DNS from new path",f.core.dnsBaseline.value()==170);
                check("NH-007 "+id+" learns TTFB from new path",f.core.ttfbBaseline.value()==900);
            }
        }
    }
    private static void pathLifetimes() throws Exception {
        transition("WiFi same iface new handle",2,WIFI,"wlan0",false,null);
        transition("WiFi to mobile",2,CELL,"rmnet0",false,null);
        transition("VPN connect",1,WIFI,"wlan0",true,"tun0");
        transition("VPN disconnect",1,WIFI,"wlan0",false,null);
        transition("VPN interface",1,WIFI,"wlan0",true,"tun1");
        transition("physical interface",1,WIFI,"wlan1",false,null);
        transition("loss",0,-1,null,false,null);
        try(Feed f=new Feed(7)) {
            f.warm(); f.path(0,false,-1,null,false,null);
            f.core.dnsBaseline.observe(40); f.core.ttfbBaseline.observe(400);
            f.path(2,true,WIFI,"wlan0",false,null);
            check("NH-007 restore resets both baselines",f.core.dnsBaseline.value()<0 && f.core.ttfbBaseline.value()<0);
        }
        try(Feed f=new Feed(7)) {
            f.warm(); long old=f.generation(); int cancels=f.web.cancels;
            for(boolean validated:new boolean[]{false,true,true}) {
                f.path(1,validated,WIFI,"wlan0",false,null);
                check("NH-007 same path validated="+validated+" preserves baselines",f.core.dnsBaseline.value()==40 && f.core.ttfbBaseline.value()==400);
                check("NH-007 same path preserves generation/history/attempts",f.generation()==old && number(f.monitor,"latencyCount")==3 && f.web.cancels==cancels);
            }
        }
    }
    private static void referenceAndRecovery() throws Exception {
        for(long reference:new long[]{20,4000}) {
            try(Feed f=new Feed(7)) {
                set(f.monitor,"responseReferenceP50",reference);
                f.path(2,true,WIFI,"wlan0",false,null);
                check("NH-007 recovery pending independently of reference="+reference,flag(f.monitor,"networkRecoveryPending") && (Boolean)call(f.monitor,"isInternetOff"));
                f.web(NetSnapshot.RESPONSE_LOSS);
                check("NH-007 failure keeps recovery/reference",flag(f.monitor,"networkRecoveryPending") && number(f.monitor,"responseReferenceP50")==reference);
                set(f.monitor,"probeNoResponse",true);
                f.web(200);
                check("NH-007 first success clears GOLD, retains GREY",!flag(f.monitor,"networkRecoveryPending") && flag(f.monitor,"probeNoResponse"));
                f.web(250);
                check("NH-007 second success retains GREY",flag(f.monitor,"probeNoResponse"));
                f.web(300);
                check("NH-007 third success recovers GREY",!flag(f.monitor,"probeNoResponse"));
                call(f.monitor,"recalculateLatency",SystemClock.now);
                check("NH-007 new median replaces reference",number(f.monitor,"responseP50")==250 && number(f.monitor,"responseReferenceP50")==250);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        String group=args.length==0?"all":args[0];
        if(!group.equals("nh007")) { displayIndependence(); sensorGuards(); }
        if(!group.equals("nh006")) { pathLifetimes(); referenceAndRecovery(); }
        System.out.println(checks+" checks, "+failures+" failures");
        if(failures>0) System.exit(1);
    }
}
