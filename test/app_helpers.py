#!/usr/bin/env python3
"""Compile and execute production version/permission helpers against platform I/O fixtures.
No APK, Android runtime, copied permission decision logic or dependencies.
"""
import os, shutil, subprocess, tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
jdk=Path(os.environ['NETHUD_JDK']) if 'NETHUD_JDK' in os.environ else Path(shutil.which('javac')).resolve().parents[1]
stubs={
'android/Manifest.java': '''package android; public final class Manifest { public static final class permission { public static final String POST_NOTIFICATIONS="android.permission.POST_NOTIFICATIONS"; } }''',
'android/os/Build.java': '''package android.os; public final class Build { public static final class VERSION { public static int SDK_INT=33; } }''',
'android/util/Log.java': '''package android.util; public final class Log { public static int w(String t,String m,Throwable e){return 0;} }''',
'android/content/pm/PackageInfo.java': '''package android.content.pm; public final class PackageInfo {public String versionName;}''',
'android/content/pm/PackageManager.java': '''package android.content.pm; public final class PackageManager {
 public static final int PERMISSION_GRANTED=0; public String version="0.6.4"; public boolean missing;
 public static final class NameNotFoundException extends Exception {}
 public PackageInfo getPackageInfo(String name,int flags)throws NameNotFoundException {
 if(!name.equals("com.nethud.app")||flags!=0)throw new AssertionError("wrong package lookup");
 if(missing)throw new NameNotFoundException(); PackageInfo p=new PackageInfo();p.versionName=version;return p;}
}''',
'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences {
 boolean getBoolean(String key,boolean fallback); Editor edit(); interface Editor {Editor putBoolean(String key,boolean value); boolean commit();}}
''',
'android/content/Context.java': '''package android.content; import android.content.pm.PackageManager;
 public class Context {public static final int MODE_PRIVATE=0;
 public String language="en";public final PackageManager pm=new PackageManager();
 public PackageManager getPackageManager(){return pm;} public String getPackageName(){return "com.nethud.app";}
 public String getString(int resource,Object...args){if(resource!=7)throw new AssertionError(); return String.format(language.equals("ru")?"Версия %1$s":"Version %1$s",args);}}
''',
'android/app/Activity.java': '''package android.app; import android.content.*;
 public class Activity extends Context {public Store store=new Store();public int grant=-1,requests;public boolean failRequest;
 public SharedPreferences getSharedPreferences(String name,int mode){if(!name.equals("nethud_notification_permission")||mode!=0)throw new AssertionError();return store;}
 public int checkSelfPermission(String p){if(!p.equals(android.Manifest.permission.POST_NOTIFICATIONS))throw new AssertionError();return grant;}
 public void requestPermissions(String[] p,int code){if(!store.value)throw new AssertionError("not persisted before dialog"); if(p.length!=1||!p[0].equals(android.Manifest.permission.POST_NOTIFICATIONS)||code!=1401)throw new AssertionError();requests++;if(failRequest)throw new IllegalStateException();}
 public static class Store implements SharedPreferences,SharedPreferences.Editor {public boolean value,write=true;
 public boolean getBoolean(String k,boolean f){if(!k.equals("requested"))throw new AssertionError();return value;}
 public Editor edit(){return this;}public Editor putBoolean(String k,boolean v){if(!k.equals("requested")||!v)throw new AssertionError();return this;}
 public boolean commit(){if(write)value=true;return write;}}
 }
''',
'com/nethud/app/R.java': '''package com.nethud.app; final class R {static final class string {static final int footer_version=7;}}''',
'com/nethud/app/AppHelpersSuite.java': '''package com.nethud.app; import android.app.Activity;import android.os.Build;import android.content.Context;
public final class AppHelpersSuite {
 static int checks;static void eq(String name,Object want,Object got){checks++;if(!want.equals(got))throw new AssertionError(name+" want="+want+" got="+got);System.out.println("PASS "+name);}
 public static void main(String[] args){
 Context c=new Context();eq("installed EN 0.6.4","Version 0.6.4",AppVersion.label(c));c.language="ru";eq("installed RU 0.6.4","Версия 0.6.4",AppVersion.label(c));
 c.pm.version="future-42";eq("metadata change RU","Версия future-42",AppVersion.label(c));c.language="en";eq("metadata change EN","Version future-42",AppVersion.label(c));
 c.pm.version=null;eq("null metadata","Version ?",AppVersion.label(c));c.pm.version="";eq("empty metadata","Version ?",AppVersion.label(c));c.pm.missing=true;eq("missing package","Version ?",AppVersion.label(c));
 Activity a=new Activity();Build.VERSION.SDK_INT=32;NotificationPermission.requestOnce(a);eq("API32 no dialog",0,a.requests);eq("API32 does not consume attempt",false,a.store.value);
 Build.VERSION.SDK_INT=33;NotificationPermission.requestOnce(a);eq("API33 fresh asks",1,a.requests);eq("attempt persisted",true,a.store.value);
 NotificationPermission.requestOnce(a);eq("denied or dismissed no repeat",1,a.requests);
 Activity recreated=new Activity();recreated.store=a.store;NotificationPermission.requestOnce(recreated);eq("recreated/process restarted no repeat",0,recreated.requests);
 a.grant=0;NotificationPermission.requestOnce(a);a.grant=-1;NotificationPermission.requestOnce(a);eq("later manual revoke no repeat",1,a.requests);
 Activity pregrant=new Activity();pregrant.grant=0;NotificationPermission.requestOnce(pregrant);eq("pregrant no dialog",0,pregrant.requests);pregrant.grant=-1;NotificationPermission.requestOnce(pregrant);eq("pregrant then revoke no dialog",0,pregrant.requests);
 Activity broken=new Activity();broken.failRequest=true;NotificationPermission.requestOnce(broken);NotificationPermission.requestOnce(broken);eq("platform failure isolated no loop",1,broken.requests);
 Activity disk=new Activity();disk.store.write=false;NotificationPermission.requestOnce(disk);NotificationPermission.requestOnce(disk);eq("persistence failure no dialog",0,disk.requests);
 Build.VERSION.SDK_INT=34;Activity newer=new Activity();NotificationPermission.requestOnce(newer);eq("API34 asks once",1,newer.requests);NotificationPermission.requestOnce(newer);eq("API34 no repeat",1,newer.requests);
 System.out.println("App helper checks="+checks+" failures=0");}}
'''
}
with tempfile.TemporaryDirectory(prefix='nethud-app-') as tmp:
    work=Path(tmp); files=[]
    for name,text in stubs.items():
        p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);files.append(p)
    files += [root/'src/com/nethud/app'/f'{n}.java' for n in ['AppVersion','NotificationPermission']]
    subprocess.run([str(jdk/'bin/javac'),'--release','11','-encoding','UTF-8','-d',str(work/'classes'),*map(str,files)],check=True)
    subprocess.run([str(jdk/'bin/java'),'-cp',str(work/'classes'),'com.nethud.app.AppHelpersSuite'],check=True,timeout=60)
