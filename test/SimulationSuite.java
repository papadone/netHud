package com.nethud.app;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.*;
import java.util.*;

/** Actual simulation source, actual monitor/core and verbatim dashboard method. */
public final class SimulationSuite {
    static int checks,failures;
    static final long ORIGIN=100000;
    static void check(String name,boolean ok){checks++;if(!ok)failures++;System.out.println((ok?"PASS ":"FAIL ")+name);}
    static Field field(Object obj,String name)throws Exception {
        Field f=(obj instanceof Class?(Class<?>)obj:obj.getClass()).getDeclaredField(name);f.setAccessible(true);return f;
    }
    static Object get(Object obj,String name)throws Exception{return field(obj,name).get(obj instanceof Class?null:obj);}
    static void set(Object obj,String name,Object v)throws Exception{field(obj,name).set(obj instanceof Class?null:obj,v);}
    static long num(Object obj,String name)throws Exception{return ((Number)get(obj,name)).longValue();}
    static boolean flag(Object obj,String name)throws Exception{return (Boolean)get(obj,name);}
    static Object call(Object obj,String name,Object...args)throws Exception {
        for(Method m:obj.getClass().getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==args.length){m.setAccessible(true);return m.invoke(obj,args);}
        throw new NoSuchMethodException(name);
    }
    static void off(){SimulationController.setEnabled(false);}
    static int index(String name){return Arrays.asList(SimulationScenario.names()).indexOf(name);}
    // Replace only scenario DATA, restored by close; no decision code is substituted.
    static final class Phases implements AutoCloseable {
        final Object[] all;final Object saved;
        Phases(SimulationScenario.Phase...phases)throws Exception {
            all=(Object[])get(SimulationScenario.class,"ALL");saved=all[0];
            Constructor<?> c=saved.getClass().getDeclaredConstructors()[0];c.setAccessible(true);
            all[0]=c.newInstance("TEST",phases);
        }
        public void close(){all[0]=saved;}
    }
    static SimulationScenario.Phase phase(long duration,long web,long dns,double jitter,int wm,int dm,long handle){
        return new SimulationScenario.Phase(duration,1,false,handle,true,8000000,200000,wm,web,dm,dns,0,jitter);
    }
    static SimulationSource source(){SimulationSource s=new SimulationSource();s.reset(ORIGIN);return s;}
    static void timing()throws Exception {
        off();int positives=0,negatives=0,early=0,late=0,wrongClock=0,overlap=0,dnsOverlap=0,webResults=0,dnsResults=0;
        for(int scenario=0;scenario<SimulationScenario.count();scenario++) {
            SimulationSource s=source();long ws=-1,ds=-1;SimulationSource.Frame previous=null;
            for(long t=0;t<=120000;t+=500){long now=ORIGIN+t;
                boolean wr=flag(s,"webRunning"),dr=flag(s,"dnsRunning");
                long oldDnsAt=num(s,"dnsResultAt"),oldDnsLatency=num(s,"dnsCapturedLatency"),oldDnsTarget=num(s,"dnsActiveTarget");
                SimulationSource.Frame f=s.frame(now,scenario,true);
                boolean samePath=previous!=null&&previous.networkHandle==f.networkHandle&&previous.physicalTransport==f.physicalTransport&&previous.vpnOn==f.vpnOn;
                if(dr&&samePath&&f.physicalTransport>=0&&flag(s,"dnsRunning")&&
                        (f.dnsDue||num(s,"dnsResultAt")!=oldDnsAt||num(s,"dnsCapturedLatency")!=oldDnsLatency||num(s,"dnsActiveTarget")!=oldDnsTarget))dnsOverlap++;
                previous=f;
                if(f.webStarted){if(wr&&!f.webDue)overlap++;ws=now;
                    long captured=num(s,"webCapturedLatency");SimulationScenario.Phase p=SimulationScenario.phaseAt(scenario,t);
                    if(p.webMode==0){if(captured>p.webLatencyMs)positives++;if(captured<p.webLatencyMs)negatives++;
                        if(num(s,"webResultAt")!=now+Math.min(5000,captured))wrongClock++;}}
                if(!dr&&flag(s,"dnsRunning")){ds=now;
                    long captured=num(s,"dnsCapturedLatency");SimulationScenario.Phase p=SimulationScenario.phaseAt(scenario,t);
                    if(p.dnsMode==0){if(captured>p.dnsLatencyMs)positives++;if(captured<p.dnsLatencyMs)negatives++;
                        if(num(s,"dnsResultAt")!=now+Math.min(5000,captured))wrongClock++;}}
                if(f.webDue&&f.webLatency>=0){webResults++;long elapsed=now-ws;if(elapsed<f.webLatency)early++;if(elapsed-f.webLatency>=500)late++;}
                if(f.dnsDue&&f.dnsLatency>=0){dnsResults++;long elapsed=now-ds;if(elapsed<f.dnsLatency)early++;if(elapsed-f.dnsLatency>=500)late++;}
            }
        }
        System.out.println("Timing observations: positive="+positives+" negative="+negatives+" early="+early+" late="+late+" wrongClock="+wrongClock+" web="+webResults+" dns="+dnsResults);
        check("NH-003 positive jitter exercised",positives>0);check("NH-003 negative jitter exercised",negatives>0);
        check("NH-003 ready timestamp uses captured latency",wrongClock==0);
        check("NH-003 no success before captured latency",early==0);
        check("NH-003 publication on first following 500ms tick",late==0);
        check("NH-003 no overlapping WEB launch",overlap==0);
        check("NH-003 DNS inflight attempt never replaced or overlapped",dnsOverlap==0);
        check("NH-003 both sensors completed",webResults>0&&dnsResults>0);
        for(long latency:new long[]{499,500,501,999,1000,1001,4999,5000,5001,6000}){
            try(Phases data=new Phases(phase(60000,latency,latency,0,0,0,1))){
                SimulationSource s=source();SimulationSource.Frame first=s.frame(ORIGIN,0,true);
                // Force the existing DNS scheduler's launch boundary to coincide with WEB.
                set(s,"nextDnsLaunchAt",ORIGIN+1);s.frame(ORIGIN+1,0,true);
                long due=ORIGIN+Math.min(latency,5000);
                SimulationSource.Frame before=s.frame(due-1,0,true);
                check("NH-003 WEB not ready at captured/deadline -1 latency="+latency,!before.webDue);
                SimulationSource.Frame at=s.frame(due,0,true);
                boolean deadline=latency>=5000;
                check("NH-003 WEB exact readiness latency="+latency,at.webDue&&at.webDeadline==deadline&&at.webLatency==(deadline?-1:latency));
                SimulationSource.Frame dnsAt=s.frame(due+1,0,true);
                check("NH-003 DNS exact readiness latency="+latency,dnsAt.dnsDue&&dnsAt.dnsDeadline==deadline&&dnsAt.dnsLatency==(deadline?-1:latency));
                check("NH-003 no relaunch on completion",!at.webStarted);
            }
        }
        // A pre-jitter SPIKE ceiling cannot guarantee staying below deadline.
        try(Phases data=new Phases(phase(60000,4500,4500,0.6,0,0,1))){
            boolean sawWeb=false,sawDns=false;
            for(long t=0;t<20000&&(!sawWeb||!sawDns);t+=500){
                SimulationSource candidate=source();long now=ORIGIN+t;
                candidate.frame(now,0,true);set(candidate,"nextDnsLaunchAt",now);candidate.frame(now,0,true);
                boolean webOver=num(candidate,"webCapturedLatency")>5000,dnsOver=num(candidate,"dnsCapturedLatency")>5000;
                if(webOver&&!sawWeb){
                    check("NH-003 positive WEB jitter beyond deadline uses 5000ms",num(candidate,"webResultAt")==now+5000);
                    SimulationSource.Frame f=candidate.frame(now+5000,0,true);
                    check("NH-003 jitter beyond deadline cannot publish WEB success",f.webDue&&f.webDeadline&&f.webLatency==-1);sawWeb=true;
                }
                // Separate fresh source: WEB observation above may have consumed DNS.
                if(dnsOver&&!sawDns){
                    candidate=source();candidate.frame(now,0,true);set(candidate,"nextDnsLaunchAt",now);candidate.frame(now,0,true);
                    check("NH-003 positive DNS jitter beyond deadline uses 5000ms",num(candidate,"dnsResultAt")==now+5000);
                    SimulationSource.Frame f=candidate.frame(now+5000,0,true);
                    check("NH-003 jitter beyond deadline cannot publish DNS success",f.dnsDue&&f.dnsDeadline&&f.dnsLatency==-1);sawDns=true;
                }
            }
            check("NH-003 WEB jitter crossing deadline exercised",sawWeb);check("NH-003 DNS jitter crossing deadline exercised",sawDns);
        }
        try(Phases data=new Phases(phase(60000,0,0,0,1,1,1))){
            SimulationSource s=source();s.frame(ORIGIN,0,true);set(s,"nextDnsLaunchAt",ORIGIN+1);s.frame(ORIGIN+1,0,true);
            check("NH-003 failure not before 5000ms",!s.frame(ORIGIN+4999,0,true).webDue);
            SimulationSource.Frame w=s.frame(ORIGIN+5000,0,true),d=s.frame(ORIGIN+5001,0,true);
            check("NH-003 WEB DEADLINE fixed 5000ms",w.webDue&&w.webDeadline&&w.webLatency==-1&&"DEADLINE".equals(w.webErrorClass)&&!w.webPathReachable);
            check("NH-003 DNS DEADLINE fixed 5000ms",d.dnsDue&&d.dnsDeadline&&d.dnsLatency==-1);
        }
        try(Phases data=new Phases(phase(1000,3000,3000,0,0,0,1),phase(60000,80,30,0,0,0,2))){
            SimulationSource s=source();s.frame(ORIGIN,0,true);set(s,"nextDnsLaunchAt",ORIGIN+1);s.frame(ORIGIN+1,0,true);
            SimulationSource.Frame f=s.frame(ORIGIN+1000,0,true);
            check("NH-003 path change cancels old attempts",!f.webDue&&!f.dnsDue&&f.webStarted&&num(s,"webCapturedLatency")==80);
            check("NH-003 DNS path change reschedules",!flag(s,"dnsRunning")&&num(s,"nextDnsLaunchAt")==ORIGIN+5000);
        }
        SimulationSource s=source();s.frame(ORIGIN,0,true);s.frame(ORIGIN+500,0,false);
        check("NH-003 probes disabled cancels both",!flag(s,"webRunning")&&!flag(s,"dnsRunning"));
        String a=trace(),b=trace();check("NH-003 reset repeatability all frame fields",a.equals(b));
    }
    static String trace()throws Exception{
        off();SimulationController.setEnabled(true);StringBuilder b=new StringBuilder();
        for(int scenario=0;scenario<=SimulationScenario.count();scenario++){
            SimulationController.startScenario(scenario);SimulationSource s=source();
            for(long t=0;t<120000;t+=500){
                if(t==10000)SimulationController.inject(2,ORIGIN+t,3500);
                SimulationSource.Frame f=s.frame(ORIGIN+t,scenario,true);
                for(Field field:SimulationSource.Frame.class.getDeclaredFields()){field.setAccessible(true);b.append(field.get(f)).append(',');}
            }
        }
        off();return b.toString();
    }
    static void intervals()throws Exception {
        SimulationSource s=source();SimulationScenario.Phase active=phase(60000,80,30,0,0,0,1);
        SimulationScenario.Phase idle=new SimulationScenario.Phase(60000,1,false,1,true,0,0,0,80,0,30);
        Constructor<NetMonitor> ctor=NetMonitor.class.getDeclaredConstructor(Context.class);ctor.setAccessible(true);NetMonitor m=ctor.newInstance(new Context());
        set(m,"currentPhysicalTransport",1);set(m,"trafficActiveUntil",ORIGIN+100000);
        long webActive=(Long)call(m,"currentPingInterval",ORIGIN),simActive=(Long)call(s,"webInterval",active);
        check("NH-003 active start-to-start interval equals production 1000ms",webActive==1000&&simActive==webActive);
        set(m,"trafficActiveUntil",0L);check("NH-003 idle interval equals production 4000ms",(Long)call(m,"currentPingInterval",ORIGIN)==4000&&(Long)call(s,"webInterval",idle)==4000);
        long dnsActive=(Long)call(s,"dnsInterval",active),dnsIdle=(Long)call(s,"dnsInterval",idle);
        check("NH-003 DNS fixed active inside production range",dnsActive>=num(NetMonitor.class,"DNS_ACTIVE_INTERVAL_MIN_MS")&&dnsActive<=num(NetMonitor.class,"DNS_ACTIVE_INTERVAL_MAX_MS"));
        check("NH-003 DNS fixed idle inside production range",dnsIdle>=num(NetMonitor.class,"DNS_IDLE_INTERVAL_MIN_MS")&&dnsIdle<=num(NetMonitor.class,"DNS_IDLE_INTERVAL_MAX_MS"));
        set(m,"trafficActiveUntil",ORIGIN+100000);set(m,"lastPingLaunch",ORIGIN);
        WebProbeRunner runner=(WebProbeRunner)get(m,"webProbeRunner");call(m,"launchPingIfNeeded",ORIGIN+999);
        check("NH-003 production active no start before 1000ms",runner.launches==0);call(m,"launchPingIfNeeded",ORIGIN+1000);
        check("NH-003 production active start at 1000ms",runner.launches==1);call(m,"launchPingIfNeeded",ORIGIN+5000);
        check("NH-003 production running prevents overlap",runner.launches==1);runner.running=false;call(m,"launchPingIfNeeded",ORIGIN+5001);
        check("NH-003 production interval measured from start",runner.launches==2);
        try(Phases data=new Phases(active)){
            s=source();s.frame(ORIGIN,0,true);s.frame(ORIGIN+500,0,true);
            check("NH-003 SIM no launch before active interval",!s.frame(ORIGIN+999,0,true).webStarted);
            check("NH-003 SIM launch at active 1000ms",s.frame(ORIGIN+1000,0,true).webStarted);
        }
    }
    static void events()throws Exception {
        off();SimulationController.setEnabled(true);int stress=SimulationScenario.count();SimulationController.startScenario(stress);
        SimulationSource s=source();DashboardInjectionFixture ui=new DashboardInjectionFixture();
        boolean autoSeen=false,matched=true,ended=false;int prior=0;
        for(long t=0;t<100000;t+=500){SystemClock.now=ORIGIN+t;s.frame(SystemClock.now,stress,true);
            int expected=(Integer)call(s,"stressInject",t);int shown=ui.selected();
            if(expected!=0)autoSeen=true;if(expected!=shown)matched=false;if(prior!=0&&expected==0)ended=true;prior=expected;
        }
        check("NH-010 automatic stress events exercised",autoSeen);check("NH-010 actual dashboard auto highlighting",matched);check("NH-010 automatic event completion exercised",ended);
        // At any automatic window, manual events must be the one applied and shown.
        for(int type=1;type<=5;type++){
            SimulationController.startScenario(stress);s.reset(ORIGIN);
            long t=0;while((Integer)call(s,"stressInject",t)==0)t+=500;
            SystemClock.now=ORIGIN+t;SimulationController.inject(type,SystemClock.now,1000);s.frame(SystemClock.now,stress,true);
            check("NH-010 manual priority and highlight type="+type,ui.selected()==type);
            SystemClock.now+=1000;
            check("NH-010 highlight remains applied until next frame type="+type,ui.selected()==type);
            s.frame(SystemClock.now,stress,true);
            int expected=(Integer)call(s,"stressInject",SystemClock.now-ORIGIN);
            check("NH-010 manual expiry returns to auto type="+type,ui.selected()==expected);
        }
        SimulationController.startScenario(0);s.reset(ORIGIN);SystemClock.now=ORIGIN;SimulationController.inject(2,ORIGIN,1000);
        s.frame(ORIGIN,0,true);check("NH-010 ordinary manual highlighting",ui.selected()==2);
        SystemClock.now=ORIGIN+1000;s.frame(SystemClock.now,0,true);check("NH-010 ordinary manual completion",ui.selected()==0);
        SimulationController.inject(1,SystemClock.now,1000);s.frame(SystemClock.now,0,true);
        SimulationController.resetScenario();check("NH-010 reset clears highlight",ui.selected()==0);
        SimulationController.startScenario(stress);s.reset(ORIGIN);SimulationController.inject(4,SystemClock.now,1000);s.frame(SystemClock.now,stress,true);
        SimulationController.startScenario(0);check("NH-010 scenario change clears highlight before next frame",ui.selected()==0);
        s.reset(ORIGIN);s.frame(SystemClock.now,0,true);check("NH-010 new scenario stays clear",ui.selected()==0);
        SimulationController.inject(5,SystemClock.now,1000);s.frame(SystemClock.now,0,true);SimulationController.setEnabled(false);
        check("NH-010 disable hides/clears highlight",ui.selected()==0);
        SimulationController.setEnabled(true);check("NH-010 enable without start remains clear",ui.selected()==0);off();
    }
    static void weak()throws Exception {
        off();SimulationController.setEnabled(true);SimulationController.startScenario(index("WEAK_SIGNAL"));SystemClock.now=ORIGIN;
        NetHudSettings.value=new HudConfig(true,true,true,true,12,0,0,0,0);
        Constructor<NetMonitor> ctor=NetMonitor.class.getDeclaredConstructor(Context.class);ctor.setAccessible(true);NetMonitor m=ctor.newInstance(new Context());call(m,"start");
        int episodes=0,last=-1;long first=-1,end=-1;boolean valid=true;StringBuilder csv=new StringBuilder("elapsed,quality,reason,rateState,rateEligible\n");
        int[] counts=new int[5];
        for(int i=0;i<=180;i++){
            long t=i*500L;SystemClock.now=ORIGIN+t;m.run();NetSnapshot snap=m.getSnapshot();int q=snap.quality;counts[q]++;
            MonitoringCore core=(MonitoringCore)get(m,"core");
            csv.append(t).append(',').append(q).append(',').append(snap.qualityReason).append(',').append(core.flowStability.getState()).append(',').append(core.rateEligible).append('\n');
            if(q==QualityClassifier.FREEZE){if(last!=q)episodes++;if(first<0)first=t;end=t;valid&=core.rateEligible&&core.flowStability.hasCurrentRateEvidence()&&core.flowStability.getState()==FlowStabilityMonitor.FREEZE&&snap.qualityReason==QualityClassifier.REASON_RATE_FREEZE;}
            last=q;
        }
        System.out.println("WEAK_SIGNAL actual NetMonitor counts="+Arrays.toString(counts)+" freezeEpisodes="+episodes+" first="+first+" last="+end);
        String output=System.getenv("NETHUD_SIM_CSV");if(output!=null)java.nio.file.Files.writeString(java.nio.file.Path.of(output),csv.toString());
        check("NH-008 actual NetMonitor has one rate FREEZE",episodes==1&&valid);
        check("NH-008 scenario description includes observed FREEZE",Boolean.getBoolean("nethud.weakDescriptionHasFreeze"));
        check("NH-008 FREEZE covers deep dip",first>=20000&&first<=38000&&end>=29000);
        check("NH-008 actual NetMonitor has WARNING",counts[QualityClassifier.WARNING]>0);
        check("NH-008 no internet ERROR",counts[QualityClassifier.ERROR]==0);
        check("NH-008 recovery on actual NetMonitor",last==QualityClassifier.OK);
        call(m,"stop");off();
    }
    public static void main(String[] args)throws Exception {
        String group=args.length==0?"all":args[0];
        if(group.equals("all")||group.equals("timing")){timing();intervals();}
        if(group.equals("all")||group.equals("events"))events();
        if(group.equals("all")||group.equals("weak"))weak();
        System.out.println("Simulation checks="+checks+" failures="+failures);if(failures!=0)System.exit(1);
    }
}
