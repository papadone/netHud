#!/usr/bin/env python3
"""Exercise actual preference methods and verbatim KPI UI handlers on JVM fixtures."""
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
    end = dashboard.index('{', start) + 1
    depth = 1
    while depth:
        depth += (dashboard[end] == '{') - (dashboard[end] == '}')
        end += 1
    return dashboard[start:end].replace('    private ', '    ', 1)


handlers = method('void chooseLargeRateUnits(boolean bits)') + '\n' + method('void updateLargeRates(NetSnapshot net)')
assert all(x not in handlers for x in ['NetMonitor', 'OverlayService', 'recreateUi'])
assert 'chooseLargeRateUnits(!settings.isLargeRateBits())' in dashboard
for folder in ['values', 'values-ru']:
    strings = {e.attrib['name']: e.text for e in ET.parse(ROOT / 'res' / folder / 'strings.xml').getroot() if e.tag == 'string'}
    assert all(strings[n] for n in ['large_rate_units', 'large_rate_bytes', 'large_rate_bits'])

stubs = {
'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences {
 boolean getBoolean(String k,boolean d);int getInt(String k,int d);float getFloat(String k,float d);String getString(String k,String d);Editor edit();
 interface Editor {Editor putBoolean(String k,boolean v);Editor putInt(String k,int v);Editor putFloat(String k,float v);Editor putString(String k,String v);void apply();}}
''',
'android/content/Context.java': '''package android.content;import java.util.*;public class Context {
 public static final String USER_SERVICE="user";public static final int MODE_PRIVATE=0;public static final Map<String,Object> disk=new HashMap<>();
 public Context getApplicationContext(){return this;}public Context createDeviceProtectedStorageContext(){return this;}
 public boolean isDeviceProtectedStorage(){return true;}public boolean moveSharedPreferencesFrom(Context c,String n){return true;}
 public Object getSystemService(String n){return new android.os.UserManager();}
 public SharedPreferences getSharedPreferences(String n,int m){if(!n.equals("nethud_settings"))throw new AssertionError(n);return new Store();}
 static class Store implements SharedPreferences {public boolean getBoolean(String k,boolean d){return (Boolean)disk.getOrDefault(k,d);}
 public int getInt(String k,int d){return (Integer)disk.getOrDefault(k,d);}public float getFloat(String k,float d){return (Float)disk.getOrDefault(k,d);}
 public String getString(String k,String d){return (String)disk.getOrDefault(k,d);}public Editor edit(){return new Edit();}}
 static class Edit implements SharedPreferences.Editor {final Map<String,Object> pending=new HashMap<>();
 public SharedPreferences.Editor putBoolean(String k,boolean v){pending.put(k,v);return this;}public SharedPreferences.Editor putInt(String k,int v){pending.put(k,v);return this;}
 public SharedPreferences.Editor putFloat(String k,float v){pending.put(k,v);return this;}public SharedPreferences.Editor putString(String k,String v){pending.put(k,v);return this;}
 public void apply(){disk.putAll(pending);}}}
''',
'android/os/UserManager.java': 'package android.os;public class UserManager {public boolean isUserUnlocked(){return false;}}',
'android/widget/TextView.java': 'package android.widget;public class TextView {public String value;public void setText(String s){value=s;}}',
'com/nethud/app/Themes.java': 'package com.nethud.app;public class Themes {public static final String ID_DARK="dark";}',
'com/nethud/app/DigitalSettingsSuite.java': '''package com.nethud.app;import android.content.*;import android.widget.TextView;import java.util.*;
public class DigitalSettingsSuite {
 static int checks;static void eq(Object a,Object b){checks++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static class Ui {final NetHudSettings settings=new NetHudSettings(new Context());NetSnapshot perfNet;
 final TextView rateRx=new TextView(),rateTx=new TextView();int saves,refreshes,notices;
 void notifySettingsChanged(){notices++;}
 void noteSettingsChanged(){saves++;}void refreshSettings(){refreshes++;}
 HANDLERS
 }
 public static void main(String[] args){
 Context.disk.clear();NetHudSettings prefs=new NetHudSettings(new Context());eq(false,prefs.isLargeRateBits());
 prefs.setHudTextColor(0xFF40C4FF);prefs.setFontSize(19);prefs.setUiLanguageId("ru");prefs.setUiThemeId("light");prefs.setPosition(false,7,43);
 Map<String,Object> old=new HashMap<>(Context.disk);Ui ui=new Ui();ui.chooseLargeRateUnits(true);
 eq(true,new NetHudSettings(new Context()).isLargeRateBits());eq(prefs.isHudVisible()?1:0,ui.notices);eq(1,ui.saves);eq(1,ui.refreshes);
 ui.chooseLargeRateUnits(false);eq(false,new NetHudSettings(new Context()).isLargeRateBits());
 for(Map.Entry<String,Object> e:old.entrySet())eq(e.getValue(),Context.disk.get(e.getKey()));
 eq(old.size()+1,Context.disk.size());eq(19f,prefs.getConfig().fontSize);eq(0xFF40C4FF,prefs.getConfig().textColor);
 ui.perfNet=new NetSnapshot(-1,null,false,null,"",125000000,312500000,-2,-1,-1,-2,-2,-2,-2,0,0,0,0,0,0,0,false,0);
 ui.chooseLargeRateUnits(true);eq("1 Gb/s",ui.rateRx.value);eq("2.5 Gb/s",ui.rateTx.value);
 ui.chooseLargeRateUnits(false);eq("125 MB/s",ui.rateRx.value);eq("312.5 MB/s",ui.rateTx.value);
 eq(125000000d,ui.perfNet.physicalRxRate);eq(312500000d,ui.perfNet.physicalTxRate);
 System.out.println("Digital settings checks="+checks+" failures=0; default, persistence across instances, unrelated preferences, immediate display, unchanged raw rates");
 }
}
'''.replace('HANDLERS', handlers),
}
with tempfile.TemporaryDirectory(prefix='nethud-digital-settings-') as tmp:
    work = Path(tmp)
    files = []
    for name, text in stubs.items():
        p = work / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)
        files.append(p)
    files += [ROOT / 'src/com/nethud/app' / (n + '.java') for n in ['NetHudSettings', 'HudConfig', 'HudColors', 'UiConfig', 'Format', 'NetSnapshot', 'QualityClassifier', 'ChannelStateClassifier']]
    subprocess.run([str(JDK / 'bin/javac'), '--release', '11', '-encoding', 'UTF-8', '-d', str(work / 'classes'), *map(str, files)], check=True)
    subprocess.run([str(JDK / 'bin/java'), '-cp', str(work / 'classes'), 'com.nethud.app.DigitalSettingsSuite'], check=True, timeout=30)
