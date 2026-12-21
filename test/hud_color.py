#!/usr/bin/env python3
"""Run actual HUD preferences/config/service and verbatim UI handlers on JVM fixtures.
Android I/O is simulated; this is not a device rendering/lifecycle test.
Invoke via test.sh or tools/run_heavy.sh. No new runtime/test dependencies.
"""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JDK = Path(os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME') or Path(shutil.which('javac')).resolve().parents[1])
dashboard = (ROOT / 'src/com/nethud/app/DashboardView.java').read_text()


def method(signature):
    start = dashboard.index('    private ' + signature)
    brace = dashboard.index('{', start)
    level = 1
    end = brace + 1
    while level:
        level += (dashboard[end] == '{') - (dashboard[end] == '}')
        end += 1
    return dashboard[start:end]


locales = {}
names = ['white', 'black', 'gray', 'blue', 'green', 'yellow', 'red']
for folder, label, colors in [
    ('values', 'HUD COLOR', ['White', 'Black', 'Gray', 'Sky blue', 'Green', 'Yellow', 'Red']),
    ('values-ru', 'ЦВЕТ HUD', ['Белый', 'Чёрный', 'Серый', 'Голубой', 'Зелёный', 'Жёлтый', 'Красный']),
]:
    values = {e.attrib['name']: e.text for e in ET.parse(ROOT / 'res' / folder / 'strings.xml').getroot() if e.tag == 'string'}
    assert values['hud_text_color'] == label
    assert [values['hud_color_' + n] for n in names] == colors
    locales[folder] = values
    print('PASS localized caption and seven color names: ' + folder, flush=True)
page = method('View createSettingsPage()') if '    private View createSettingsPage()' in dashboard else dashboard
assert page.index('createHudColorRow(),') < page.index('createHudPage(),')
row = method('View createHudColorRow()')
assert 'label.setText(text(R.string.hud_text_color))' in row
assert 'option.setContentDescription(names[i])' in row
assert 'chooseHudColor(color)' in row
assert 'AlertDialog' not in row
print('PASS inline color row above size/position, accessible localized swatches', flush=True)

stubs = {
'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences {
 boolean getBoolean(String k,boolean d); int getInt(String k,int d); float getFloat(String k,float d); String getString(String k,String d); Editor edit();
 interface Editor {Editor putBoolean(String k,boolean v); Editor putInt(String k,int v); Editor putFloat(String k,float v); Editor putString(String k,String v);void apply();}}
''',
'android/content/Context.java': '''package android.content; import android.content.res.Resources; import android.view.WindowManager;
public class Context {
 public static final String USER_SERVICE="user",POWER_SERVICE="power",WINDOW_SERVICE="window",NOTIFICATION_SERVICE="notification";public static final int MODE_PRIVATE=0;
 public static final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public final WindowManager wm=new WindowManager();public final Resources resources=new Resources();
 public Context getApplicationContext(){return this;}public Context createDeviceProtectedStorageContext(){return this;}public boolean isDeviceProtectedStorage(){return true;}
 public boolean moveSharedPreferencesFrom(Context c,String n){return true;} public Resources getResources(){return resources;}public String getPackageName(){return "com.nethud.app";}
 public Object getSystemService(String n){switch(n){case "user":return new android.os.UserManager();case "window":return wm;case "power":return new android.os.PowerManager();default:return new android.app.NotificationManager();}}
 public String getString(int n){return Integer.toString(n);}public void unregisterReceiver(Object r){}
 public SharedPreferences getSharedPreferences(String n,int m){if(!n.equals("nethud_settings")||m!=0)throw new AssertionError();return new Store();}
 static class Store implements SharedPreferences {
 public boolean getBoolean(String k,boolean d){return (Boolean)values.getOrDefault(k,d);} public int getInt(String k,int d){return (Integer)values.getOrDefault(k,d);}
 public float getFloat(String k,float d){return (Float)values.getOrDefault(k,d);}public String getString(String k,String d){return (String)values.getOrDefault(k,d);}
 public Editor edit(){return new Edit();}}
 static class Edit implements SharedPreferences.Editor {final java.util.Map<String,Object> pending=new java.util.HashMap<>();
 public Edit putBoolean(String k,boolean v){pending.put(k,v);return this;}public Edit putInt(String k,int v){pending.put(k,v);return this;}
 public Edit putFloat(String k,float v){pending.put(k,v);return this;}public Edit putString(String k,String v){pending.put(k,v);return this;}public void apply(){values.putAll(pending);}}
}''',
'android/content/Intent.java': '''package android.content; public class Intent {String action;public Intent(Context c,Class<?> k){}public Intent setAction(String a){action=a;return this;}public String getAction(){return action;}public int getIntExtra(String k,int d){return d;} public String getStringExtra(String k){return null;}}''',
'android/content/res/Configuration.java': '''package android.content.res; public class Configuration {public static final int ORIENTATION_LANDSCAPE=2;public int orientation=1;}''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources {public final Configuration config=new Configuration();public Configuration getConfiguration(){return config;}public int getIdentifier(String a,String b,String c){return 1;}}''',
'android/app/Service.java': '''package android.app; import android.content.*; import android.content.res.Configuration;public class Service extends Context {
 public static final int START_NOT_STICKY=2,START_STICKY=1;public int creates,destroys,stops;
 public void onCreate(){creates++;}public void onDestroy(){destroys++;}public void stopSelf(){stops++;}public void stopSelf(int id){stops++;}public static final int STOP_FOREGROUND_REMOVE=1;public void stopForeground(int flags){}public void startForeground(int id,Notification n){}
 public void onConfigurationChanged(Configuration c){}public int onStartCommand(Intent i,int f,int s){return 0;}public android.os.IBinder onBind(Intent i){return null;}}
''',
'android/app/Activity.java': '''package android.app;import android.content.*;public class Activity extends Context {public com.nethud.app.OverlayService service;public int starts;
 public Object startService(Intent i){starts++;if(!i.getAction().equals(com.nethud.app.OverlayService.ACTION_REFRESH_SETTINGS))throw new AssertionError();service.onStartCommand(i,0,starts);return null;}}''',
'android/app/Notification.java': '''package android.app;import android.content.Context;public class Notification {public static class Builder {public Builder(Context c,String s){}public Builder setContentTitle(String s){return this;}public Builder setContentText(String s){return this;}public Builder setSmallIcon(int n){return this;}public Builder setOngoing(boolean v){return this;}public Notification build(){return new Notification();}}}''',
'android/app/NotificationChannel.java': '''package android.app;public class NotificationChannel {public NotificationChannel(String a,String b,int c){}}''',
'android/app/NotificationManager.java': '''package android.app;public class NotificationManager {public static final int IMPORTANCE_LOW=1;public void createNotificationChannel(NotificationChannel c){}}''',
'android/graphics/Typeface.java': '''package android.graphics;public class Typeface {public static final Typeface MONOSPACE=new Typeface();}''',
'android/graphics/PixelFormat.java': '''package android.graphics;public class PixelFormat {public static final int TRANSLUCENT=-3;}''',
'android/os/Handler.java': '''package android.os;public class Handler {public Handler(Looper l){}public void removeCallbacks(Runnable r){}public void post(Runnable r){}public void postDelayed(Runnable r,long n){}}''',
'android/os/Looper.java': '''package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}''',
'android/os/IBinder.java': '''package android.os;public interface IBinder {}''',
'android/os/PowerManager.java': '''package android.os;public class PowerManager {}''',
'android/os/UserManager.java': '''package android.os;public class UserManager {public boolean isUserUnlocked(){return false;}}''',
'android/os/SystemClock.java': '''package android.os;public class SystemClock {public static long elapsedRealtime(){return 10000;}}''',
'android/provider/Settings.java': '''package android.provider;public class Settings {public static boolean allowed=true;public static boolean canDrawOverlays(android.content.Context c){return allowed;}}''',
'android/util/Log.java': '''package android.util;public class Log {public static int e(String t,String m,Throwable e){throw new AssertionError(m,e);}public static int e(String t,String m){throw new AssertionError(m);}public static int w(String t,String m){return 0;}public static int w(String t,String m,Throwable e){throw new AssertionError(m,e);}}''',
'android/util/TypedValue.java': '''package android.util;public class TypedValue {public static final int COMPLEX_UNIT_PX=0;}''',
'android/view/Gravity.java': '''package android.view;public class Gravity {public static final int TOP=1,CENTER_HORIZONTAL=2;}''',
'android/view/View.java': '''package android.view;public class View {public static final int VISIBLE=0,INVISIBLE=4;public boolean selected;public int visibility;public void setSelected(boolean v){selected=v;}public void setVisibility(int v){visibility=v;}}''',
'android/view/WindowManager.java': '''package android.view;import android.widget.TextView;public class WindowManager {public TextView attached;public int adds,removes,updates;public LayoutParams params;
 public void addView(TextView v,LayoutParams p){if(attached!=null)throw new AssertionError();attached=v;params=p;adds++;}public void removeView(TextView v){if(attached!=v)throw new AssertionError();attached=null;removes++;}public void updateViewLayout(TextView v,LayoutParams p){if(attached!=v)throw new AssertionError();params=p;updates++;}
 public static class LayoutParams {public static final int WRAP_CONTENT=-2,TYPE_APPLICATION_OVERLAY=2038,FLAG_NOT_FOCUSABLE=8,FLAG_NOT_TOUCH_MODAL=32,FLAG_LAYOUT_IN_SCREEN=256,FLAG_LAYOUT_NO_LIMITS=512,LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS=3;public int x,y,gravity,layoutInDisplayCutoutMode;public LayoutParams(int a,int b,int c,int d,int e){}}}''',
'android/widget/TextView.java': '''package android.widget;import android.content.Context;import android.graphics.Typeface;public class TextView {public int color;public float size;public String value;public TextView(Context c){}public void setTypeface(Typeface t){}public void setPadding(int a,int b,int c,int d){}public void setText(String s){value=s;}public void setTextColor(int c){color=c;}public void setTextSize(int u,float s){size=s;}}''',
'android/widget/FrameLayout.java': '''package android.widget;public class FrameLayout extends android.view.View {public final android.view.View ring=new android.view.View();public android.view.View getChildAt(int i){if(i!=0)throw new AssertionError();return ring;}}''',
'android/R.java': '''package android;public class R {public static class drawable {public static final int ic_dialog_info=1;}}''',
'com/nethud/app/Themes.java': '''package com.nethud.app;public class Themes {public static final String ID_DARK="dark";}''',
'com/nethud/app/UiResources.java': '''package com.nethud.app;public class UiResources {public static android.content.Context context(android.content.Context c,String l){return c;}}''',
'com/nethud/app/ScreenStateReceiver.java': '''package com.nethud.app;public class ScreenStateReceiver {public ScreenStateReceiver(ScreenStateListener l){}}''',
'com/nethud/app/Receivers.java': '''package com.nethud.app;public class Receivers {public static boolean isScreenInteractive(android.os.PowerManager p){return true;}public static void registerScreen(android.content.Context c,ScreenStateReceiver r){}}''',
'com/nethud/app/NetMonitor.java': '''package com.nethud.app;public class NetMonitor {public static int acquisitions,releases;public static NetMonitor acquire(android.content.Context c){acquisitions++;return new NetMonitor();}public void release(){releases++;}static final NetSnapshot latest=new NetSnapshot();public NetSnapshot getSnapshot(){return latest;}}''',
'com/nethud/app/NetSnapshot.java': '''package com.nethud.app;public class NetSnapshot {public static final long RESPONSE_UNKNOWN=-2;public double physicalRxRate=100000,physicalTxRate=125000000;public long responseP50=3;public boolean internetOff;}''',
}
stubs['com/nethud/app/MonitoringControl.java'] = """package com.nethud.app; import android.content.Intent;
class MonitoringControl {
 static boolean requested(Intent i){return false;}
 static boolean current(Intent i){return false;}
 static void started(OverlayService s,NetHudSettings p,boolean m){}
 static void failed(Intent i){throw new AssertionError();}
 static void detached(OverlayService s){}
}"""
resources = sorted(locales['values'])
stubs['com/nethud/app/R.java'] = 'package com.nethud.app;public class R {public static class string {' + ''.join(f'public static final int {n}={i};' for i, n in enumerate(resources)) + '}}'
handlers = '\n'.join(method(s) for s in ['void chooseHudColor(int color)', 'void notifySettingsChanged()', 'void refreshHudColors()'])
stubs['com/nethud/app/HudColorUiFixture.java'] = '''package com.nethud.app;import android.content.Intent;import android.util.Log;import android.widget.FrameLayout;import android.view.View;
class HudColorUiFixture {final android.app.Activity owner;final NetHudSettings settings;final View[] hudColorOptions=new View[7];final int VISIBLE=0,INVISIBLE=4;int saves,refreshes;
 HudColorUiFixture(OverlayService s){owner=new android.app.Activity();owner.service=s;settings=new NetHudSettings(owner);for(int i=0;i<7;i++)hudColorOptions[i]=new FrameLayout();}
 void noteSettingsChanged(){saves++;}void refreshSettings(){refreshes++;refreshHudColors();}void select(int c){chooseHudColor(c);}
''' + handlers + '\n}'
print('Verbatim HUD UI handlers SHA256=' + hashlib.sha256(handlers.encode()).hexdigest(), flush=True)
stubs['com/nethud/app/HudColorSuite.java'] = '''package com.nethud.app;import android.content.*;import android.widget.*;
public class HudColorSuite {
 static int checks;static void eq(String n,Object want,Object got){checks++;if(!want.equals(got))throw new AssertionError(n+" want="+want+" got="+got);}
 static void refresh(OverlayService s){s.onStartCommand(new Intent(s,OverlayService.class).setAction(OverlayService.ACTION_REFRESH_SETTINGS),0,1);}
 public static void main(String[] args){
 Context.values.clear();Context c=new Context();NetHudSettings prefs=new NetHudSettings(c);eq("fresh white",0xFFFFFFFF,prefs.getHudTextColor());
 prefs.setFontSize(24);prefs.setPosition(false,7,43);prefs.setPosition(true,9,65);prefs.setUiThemeId("light");
 OverlayService service=new OverlayService();service.onCreate();refresh(service);TextView hud=service.wm.attached;
 eq("light theme default white",0xFFFFFFFF,hud.color);eq("font size",24f,hud.size);HudColorUiFixture ui=new HudColorUiFixture(service);
 prefs.setRxEnabled(true);prefs.setTxEnabled(true);
 for(boolean bits:new boolean[]{false,true,false}){prefs.setLargeRateBits(bits);refresh(service);
 eq("immediate rx",true,hud.value.contains(bits?"800Kb↓":"100KB↓"));eq("immediate tx",true,hud.value.contains(bits?"1Gb↑":"125MB↑"));}
 prefs.setLatencyEnabled(true);
 NetSnapshot sample=NetMonitor.latest;
 for(boolean bits:new boolean[]{false,true}){
  prefs.setLargeRateBits(bits);
  for(double transition:new double[]{0,0.5,999.5,1050,999950,999950000,99999000000000d}){
   double raw=transition/(bits?8:1);
   for(double n:new double[]{Math.nextDown(raw),raw,Math.nextUp(raw),999900,1e13,1e20,Double.MAX_VALUE,Double.NaN,Double.POSITIVE_INFINITY,-1}){
    sample.physicalRxRate=n;sample.physicalTxRate=n;
    String expected=Format.largeRate(n,bits).replace(" ","").replace("/s","");
    eq("compact parity",expected,Format.hudRate(n,bits));
    eq("seven or fewer",true,expected.length()<=7);
    refresh(service);
    String field=" ".repeat(7-expected.length())+expected;
    eq("fixed arrows and original latency field",field+"↓ "+field+"↑ |    3ms",hud.value);
   }
  }
 }
 sample.physicalRxRate=100000;sample.physicalTxRate=125000000;
 int acquired=NetMonitor.acquisitions;int[] colors={0xFFFFFFFF,0xFF000000,0xFF808080,0xFF40C4FF,0xFF4CAF50,0xFFFFEB3B,0xFFF44336};
 for(int i=0;i<colors.length;i++){
  eq("palette order",colors[i],HudColors.colorAt(i));eq("palette index",i,HudColors.indexOf(colors[i]));
  ui.select(colors[i]);eq("saved",colors[i],new NetHudSettings(c).getHudTextColor());eq("config",colors[i],prefs.getConfig().textColor);eq("immediate before next timer",colors[i],hud.color);
  eq("same HUD",hud,service.wm.attached);eq("no service recreate",1,service.creates);eq("no stop",0,service.stops);eq("no detach",0,service.wm.removes);eq("no sensor acquire",acquired,NetMonitor.acquisitions);eq("no sensor release",0,NetMonitor.releases);
  for(int j=0;j<7;j++){eq("swatch selection",i==j,ui.hudColorOptions[j].selected);eq("selection ring",i==j?0:4,((FrameLayout)ui.hudColorOptions[j]).ring.visibility);}
  for(String theme:new String[]{"dark","amoled","light"}){prefs.setUiThemeId(theme);refresh(service);eq("theme independent",colors[i],hud.color);}
  prefs.setUiLanguageId("ru");refresh(service);eq("RU independent",colors[i],hud.color);prefs.setUiLanguageId("en");refresh(service);eq("EN independent",colors[i],hud.color);
  service.getResources().config.orientation=2;service.onConfigurationChanged(service.getResources().config);eq("rotation color",colors[i],hud.color);eq("landscape x",9,service.wm.params.x);eq("landscape y",65,service.wm.params.y);
  service.getResources().config.orientation=1;service.onConfigurationChanged(service.getResources().config);eq("portrait x",7,service.wm.params.x);eq("portrait y",43,service.wm.params.y);
  service.run();eq("tick color",colors[i],hud.color);
 }
 eq("seven saves",7,ui.saves);eq("seven immediate refresh intents",7,ui.owner.starts);
 HudConfig snapshot=prefs.getConfig();prefs.setHudTextColor(colors[1]);eq("immutable snapshot",colors[6],snapshot.textColor);
 eq("legacy config default",HudColors.DEFAULT,new HudConfig(true,true,true,true,12,0,0,0,0).textColor);
 prefs.setHudTextColor(0x00000000);eq("transparent rejected",HudColors.DEFAULT,prefs.getHudTextColor());
 c.getSharedPreferences("nethud_settings",0).edit().putInt("hud_text_color",0x12345678).apply();eq("unknown stored color fallback",HudColors.DEFAULT,prefs.getHudTextColor());
 service.onScreenStateChanged(false);ui.select(colors[3]);eq("screen off updates existing view",colors[3],hud.color);eq("screen off stays detached",null==service.wm.attached,true);
 service.onScreenStateChanged(true);eq("screen on same view",hud,service.wm.attached);eq("screen on color",colors[3],hud.color);
 service.onDestroy();OverlayService restarted=new OverlayService();restarted.onCreate();refresh(restarted);eq("service recreation persists",colors[3],restarted.wm.attached.color);eq("font unchanged",24f,restarted.wm.attached.size);
 eq("size preference unchanged",24f,prefs.getFontSize());eq("position unchanged",7,prefs.getX(false));
 restarted.onDestroy();System.out.println("HUD color checks="+checks+" failures=0");
 }}'''
if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='nethud-hud-color-') as tmp:
        work = Path(tmp)
        files = []
        for name, content in stubs.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
            files.append(path)
        for name in ['Format', 'HudColors', 'HudConfig', 'NetHudSettings', 'UiConfig', 'ScreenStateListener', 'PollingIntervals', 'OverlayService']:
            files.append(ROOT / f'src/com/nethud/app/{name}.java')
        subprocess.run([str(JDK / 'bin/javac'), '--release', '11', '-encoding', 'UTF-8', '-d', str(work / 'classes'), *map(str, files)], check=True)
        subprocess.run([str(JDK / 'bin/java'), '-cp', str(work / 'classes'), 'com.nethud.app.HudColorSuite'], check=True, timeout=60)
