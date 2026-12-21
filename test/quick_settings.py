"""JVM lifecycle integration. Use the actual monitor, probe runners, tile, receiver,
service and settings. Android callbacks and worker queues are explicitly driven.
No live network or device is involved.
"""
from pathlib import Path
import subprocess
import tempfile

from hud_color import ROOT, JDK, stubs
import sys
sys.path.insert(0, str(ROOT / "tools"))
from source_sets import project

app = ROOT / 'src/com/nethud/app'
fixtures = dict(stubs)
for name in ['NetSnapshot', 'NetMonitor', 'MonitoringControl', 'HudColorSuite', 'HudColorUiFixture']:
    del fixtures[f'com/nethud/app/{name}.java']
for folder in ['support', 'sensors/support']:
    for path in (ROOT / 'test' / folder / 'android').rglob('*.java'):
        if path.name != 'Log.java':
            fixtures[str(path.relative_to(ROOT / 'test' / folder))] = path.read_text()
fixtures['android/content/Context.java'] = stubs['android/content/Context.java'].replace(
    'public class Context {', '''public class Context {
 public static final String CONNECTIVITY_SERVICE="network",TELEPHONY_SERVICE="phone";
 public static final android.net.ConnectivityManager cm = new android.net.ConnectivityManager();
 public static Intent request;
 public static boolean denied;
 public Object startForegroundService(Intent i){
    if(denied) throw new IllegalStateException();
    request=i; return i;
 }
 public boolean stopService(Intent i){return false;}
''').replace('switch(n){', 'switch(n){case "network":return cm;case "phone":return null;')
fixtures['android/content/Intent.java'] = '''package android.content;
public class Intent {
 public static final String ACTION_LOCKED_BOOT_COMPLETED="locked", ACTION_BOOT_COMPLETED="boot";
 public final Class<?> target;
 private String action,key,value;
 public Intent(Context c,Class<?> k){target=k;}
 public Intent setAction(String a){action=a;return this;}
 public String getAction(){return action;}
 public int getIntExtra(String k,int d){return d;}
 public Intent putExtra(String k,String v){key=k;value=v;return this;}
 public String getStringExtra(String k){return k.equals(key)?value:null;}
}'''
fixtures['android/content/BroadcastReceiver.java'] = '''package android.content;
public abstract class BroadcastReceiver { public abstract void onReceive(Context c,Intent i); }'''
fixtures['android/app/Service.java'] = fixtures['android/app/Service.java'].replace(
    'public void startForeground(int id,Notification n){}',
    '''public boolean posted,deny;
    public void startForeground(int id,Notification n){
        if(deny) throw new IllegalStateException();
        posted=true;
    }''').replace('stopForeground(int flags){}', 'stopForeground(int flags){posted=false;}')
fixtures['android/app/Activity.java'] = '''package android.app;
public class Activity extends android.content.Context {
 protected void onResume(){} protected void onPause(){} protected void onDestroy(){}
}'''
fixtures['android/service/quicksettings/Tile.java'] = '''package android.service.quicksettings;
public class Tile {
 public static final int STATE_INACTIVE=1,STATE_ACTIVE=2;
 public int state,updates;
 public CharSequence label,subtitle;
 public void setLabel(CharSequence s){label=s;}
 public void setSubtitle(CharSequence s){subtitle=s;}
 public void setState(int s){state=s;}
 public void updateTile(){updates++;}
}'''
fixtures['android/service/quicksettings/TileService.java'] = '''package android.service.quicksettings;
public class TileService extends android.app.Service {
 public Tile tile=new Tile();
 public Tile getQsTile(){return tile;}
 public void onStartListening(){} public void onStopListening(){} public void onTileRemoved(){} public void onClick(){}
}'''
fixtures['android/os/HandlerThread.java'] = '''package android.os;
public class HandlerThread {
 public static int live;
 public HandlerThread(String s,int priority){}
 public void start(){live++;} public boolean quit(){live--;return true;}
 public Looper getLooper(){return new Looper();}
}'''
fixtures['android/os/Process.java'] = fixtures['android/os/Process.java'].replace(
    'public static long getElapsedCpuTime() { return 0L;',
    'public static final int THREAD_PRIORITY_BACKGROUND=10; public static int samples; public static long getElapsedCpuTime() { samples++;return 0L;')
fixtures['android/util/Log.java'] = fixtures['android/util/Log.java'].replace(
    'public static int w(String t,String m,Throwable e){throw new AssertionError(m,e);}',
    'public static int w(String t,String m,Throwable e){if(!(e instanceof IllegalStateException))throw new AssertionError(e);return 0;}')
fixtures['com/nethud/app/NetworkWatcher.java'] = (ROOT / 'test/sensors/support/com/nethud/app/NetworkWatcher.java').read_text()

# Exercise the exact subscription, release, dashboard timer and resume paths.
def method(src, sig):
    start = src.index(sig)
    pos = src.index('{', start) + 1
    level = 1
    while level:
        level += (src[pos] == '{') - (src[pos] == '}')
        pos += 1
    return src[start:pos]

activity = project((app / 'MainActivity.java').read_text(), False, 'MainActivity.java')
methods = [method(activity, signature) for signature in (
    'protected void onResume()', 'private void syncDashboard()', 'private void releaseDashboard()',
    'private void dropMonitor()', 'private void startHudServiceIfAllowed()', 'protected void onPause()',
    'protected void onDestroy()', 'public void run()')]
dashboard = (app / 'DashboardView.java').read_text()
assert 'MonitoringControl.resume(owner)' in method(dashboard, 'void setMonitoringPaused(')
assert 'settings.isMonitoringPaused()' in method(dashboard, 'private void notifySettingsChanged()')
assert 'settings.isMonitoringPaused()' in method(dashboard, 'private void sendHudPosition(')
fixtures['com/nethud/app/Screen.java'] = '''package com.nethud.app;
import android.content.Intent;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
class Screen extends android.app.Activity implements Runnable {
 final NetHudSettings settings=new NetHudSettings(this);
 final Handler handler=new Handler(Looper.getMainLooper());
 final Runnable monitoringChanged=this::syncDashboard;
 NetMonitor netMonitor;
 long lastGraphUiUpdate,lastChartUpdate;
 final Screen dashboard=this;
 boolean paused; int renders, bannerRefresh;
 void refreshUpdateBanner(){bannerRefresh++;}
 void setMonitoringPaused(boolean b){paused=b;}
 void onHostResume(){} void onHostPause(){}
 void updateDashboard(NetSnapshot s,NetLoadSnapshot a,NetLoadSnapshot b){renders++;}
 void updateGraphs(NetHistorySnapshot h){} void updateCpuChart(NetMonitor m){}
 static class NotificationPermission {static void requestOnce(Screen s){}}
''' + '\n'.join(methods) + '\n}'
fixtures['com/nethud/app/UpdateBridge.java'] = '''package com.nethud.app;
class UpdateBridge {
 static Runnable listener;
 static void startup(Screen a){}
 static void observe(Runnable callback){listener=callback;callback.run();}
 static void unobserve(){listener=null;}
 static void simulateResult(){if(listener!=null)listener.run();}
}'''
names = '''ChannelStateClassifier ChannelStateStabilizer FlowStabilityMonitor NetworkRateBaseline
LatencyBaseline QualityClassifier NetSnapshot ResponseProbe DnsProbe LatencyListener ReachabilityClassifier
ReachabilityEvidence TrafficSnapshot DnsTelemetry ChannelStateHistory QualityHistory NetHistorySnapshot
MonitoringCore TrafficWindow QualityTimeline HudConfig HudColors NetLoadSnapshot PollingIntervals
ThreadCpuSampler NetworkDirtyListener ScreenStateListener WebProbeRunner DnsProbeRunner NetMonitor
NetHudSettings Format UiConfig MonitoringTile MonitoringControl OverlayService BootReceiver'''.split()
with tempfile.TemporaryDirectory(prefix='nethud-qs-') as tmp:
    work = Path(tmp)
    for name, data in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(data)
    for variant in ('development', 'release'):
        sources = list(work.rglob('*.java')) + [ROOT / 'test/QuickSettingsSuite.java']
        for name in names:
            src = app / (name + '.java')
            if name == 'NetMonitor':
                target = work/'NetMonitor.java'
                target.write_text(project(src.read_text(), variant == 'development', src.name))
                if target not in sources:
                    sources.append(target)
            else:
                sources.append(src)
        if variant == 'development':
            sources.extend(p for p in (ROOT / 'variants/development/src').rglob('*.java')
                           if p.name.startswith('Simulation'))
        classes = work / variant
        subprocess.run([JDK/'bin/javac', '--release', '11', '-encoding', 'UTF-8',
                        '-d', classes, *sources], check=True)
        subprocess.run([JDK/'bin/java', '-cp', classes, 'com.nethud.app.QuickSettingsSuite', variant],
                       check=True, timeout=45)
