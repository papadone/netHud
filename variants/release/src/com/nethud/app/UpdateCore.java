package com.nethud.app;

import android.app.Activity;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

final class UpdateCore {
    static final String API = "https://api.github.com/repos/papadone/netHud/releases/latest";
    static final String PIN = "a7000661ff986d80d5732a651a4101cb1ac76c00c68b0d19a013891c86c4179e";
    static final String PREF = "release_updates";
    static final long DAY = 86400000L;
    static final int JOB = 60701;
    static final long MAX_JSON = 256 * 1024;
    static final long MAX_SUMS = 128 * 1024;
    static final long MAX_APK = 100L * 1024 * 1024;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.atomic.AtomicReference<String> operation = new java.util.concurrent.atomic.AtomicReference<>("idle");
    private static volatile boolean cancelDownload;
    private static volatile boolean permissionPending;
    static String operation() { return operation.get(); }

    interface Listener { void changed(String state); }
    private static final java.util.concurrent.CopyOnWriteArrayList<Listener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    static void listen(Listener value) { if(value!=null) listeners.addIfAbsent(value); }
    static void unlisten(Listener value) { listeners.remove(value); }
    private static void repaint(Context c) {
        String value=prefs(c).getString("state","idle");
        for(Listener l:listeners) new Handler(Looper.getMainLooper()).post(() -> l.changed(value));
    }
    private static void state(Context c, String value) {
        prefs(c).edit().putString("state", value).apply();
        repaint(c);
    }
    private static void finishOperation(Context c) { UpdateFlow.finish(operation,()->repaint(c)); }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", true); }
    static void enable(Context c, boolean on) {
        prefs(c).edit().putBoolean("enabled", on).apply();
        if (on) schedule(c); else ((JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB);
    }
    static void startup(Context c) { schedule(c); check(c, false); }
    static void schedule(Context c) {
        if (!enabled(c)) return;
        JobScheduler scheduler=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(scheduler.getPendingJob(JOB)!=null) return;
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true).setPeriodic(DAY).build();
        scheduler.schedule(job);
    }
    static boolean newer(String a, String b) { return UpdateRules.newer(a,b); }
    static String installedVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch(Exception e) { return "0.0.0"; }
    }
    static boolean check(Context c, boolean manual) { return check(c,manual,new UpdateFlow.CheckHandle(null)); }
    static boolean check(Context c, boolean manual, UpdateFlow.CheckHandle handle) {
        Context app=c.getApplicationContext();
        long now=System.currentTimeMillis();
        if (!UpdateRules.shouldCheck(enabled(app),manual,now,prefs(app).getLong("last",0))) return false;
        if (!prefs(app).getString("expected","").isEmpty()) return false;
        if (!operation.compareAndSet("idle","checking")) return false;
        if (!manual && !enabled(app)) { operation.set("idle"); return false; }
        String priorState=prefs(app).getString("state","idle");
        long priorLast=prefs(app).getLong("last",0);
        String priorVersion=prefs(app).getString("available","");
        boolean priorReady="ready".equals(prefs(app).getString("state",""));
        boolean priorInstalled="installed".equals(prefs(app).getString("state",""));
        prefs(app).edit().putLong("last",now).apply();
        state(app,"checking");
        EXEC.execute(() -> {
            try {
                byte[] raw=fetch(API, MAX_JSON, false);
                JSONObject r=new JSONObject(new String(raw, java.nio.charset.StandardCharsets.UTF_8));
                if(r.optBoolean("draft") || r.optBoolean("prerelease")) throw new IllegalArgumentException("nonstable release");
                String tag=r.getString("tag_name");
                if(!UpdateRules.stable(tag)) throw new IllegalArgumentException("invalid tag");
                String version=tag.substring(1);
                String filename="NetHUD-"+version+"-release.apk";
                JSONArray assets=r.getJSONArray("assets");
                JSONObject apk=null, sums=null;
                for(int i=0;i<assets.length();i++) {
                    JSONObject a=assets.getJSONObject(i);
                    if(filename.equals(a.optString("name"))) { if(apk!=null) throw new IllegalArgumentException("duplicate APK"); apk=a; }
                    if("SHA256SUMS".equals(a.optString("name"))) { if(sums!=null) throw new IllegalArgumentException("duplicate sums"); sums=a; }
                }
                if(apk==null || sums==null) throw new IllegalArgumentException("missing assets");
                String apkUrl=apk.getString("browser_download_url"), sumUrl=sums.getString("browser_download_url");
                if(!UpdateRules.assetUrls(tag,apkUrl,sumUrl)) throw new IllegalArgumentException("asset URL");
                long size=apk.getLong("size");
                if(size<1 || size>MAX_APK) throw new IllegalArgumentException("asset size");
                String digest=apk.optString("digest","");
                if(!digest.isEmpty() && !digest.matches("sha256:[a-fA-F0-9]{64}")) throw new IllegalArgumentException("asset digest");
                handle.apply(()->{
                    SharedPreferences pref=prefs(app);
                    SharedPreferences.Editor ed=pref.edit();
                    if(!newer(version,installedVersion(app))) {
                        clearAvailable(app);
                        state(app,priorInstalled?"installed":"current");
                    } else {
                        boolean same=version.equals(priorVersion) && apkUrl.equals(pref.getString("apk_url",""))
                                && sumUrl.equals(pref.getString("sum_url","")) && size==pref.getLong("size",-1)
                                && digest.equals(pref.getString("digest",""));
                        if(!same) { new File(app.getFilesDir(),"update-verified.apk").delete(); ed.remove("verified_hash"); }
                        ed.putString("available",version).putString("apk_url",apkUrl).putString("sum_url",sumUrl)
                          .putLong("size",size).putString("digest",digest)
                          .putString("notes",r.optString("body","").substring(0,Math.min(4096,r.optString("body","").length()))).apply();
                        boolean ready=same && priorReady && new File(app.getFilesDir(),"update-verified.apk").isFile();
                        state(app,ready?"ready":"available");
                        if(enabled(app)) notifyOnce(app,version);
                    }
                });
            } catch(Exception e) {
                handle.apply(()->{
                    prefs(app).edit().putString("last_error",UpdateRules.failureState(e,false)).apply();
                    state(app,priorReady && new File(app.getFilesDir(),"update-verified.apk").isFile()
                            ?"ready":UpdateRules.failureState(e,false));
                });
            }
            finally {
                if(handle.stopped()) {
                    prefs(app).edit().putLong("last",priorLast).apply();
                    state(app,priorState);
                }
                finishOperation(app);
                handle.finish();
            }
        });
        return true;
    }
    private static void clearAvailable(Context c) {
        prefs(c).edit().remove("available").remove("apk_url").remove("sum_url")
                .remove("size").remove("digest").remove("notes").remove("verified_hash")
                .remove("progress").apply();
        new File(c.getFilesDir(),"update-verified.apk").delete();
        ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(607);
    }
    private static void notifyOnce(Context c,String version) {
        if(!enabled(c) || !version.equals(prefs(c).getString("available",""))) return;
        SharedPreferences p=prefs(c);
        if(!UpdateRules.notifyVersion(version,p.getString("notified",""))) return;
        p.edit().putString("notified",version).apply();
        boolean ru=UpdateAppearance.russian(c);
        NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("updates",ru?"Обновления NetHUD":"NetHUD updates",NotificationManager.IMPORTANCE_DEFAULT));
        Intent open=new Intent(c,UpdateActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi=PendingIntent.getActivity(c,607,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent later=new Intent(c,UpdateResultReceiver.class).setAction("com.nethud.app.UPDATE_LATER");
        PendingIntent laterIntent=PendingIntent.getBroadcast(c,608,later,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,"updates").setSmallIcon(R.drawable.ic_stat_nethud)
                .setContentTitle("NetHUD " + version).setContentText(ru?"Доступно обновление":"Update available")
                .setContentIntent(pi).addAction(0,ru?"Обновить":"Update",pi)
                .addAction(0,ru?"Позже":"Later",laterIntent).setAutoCancel(true).build();
        try { nm.notify(607,n); } catch(SecurityException ignored) { }
    }
    static byte[] fetch(String address,long limit,boolean apk) throws Exception {
        URL url=new URL(address);
        for(int hop=0;hop<5;hop++) {
            if(!"https".equals(url.getProtocol())) throw new IllegalArgumentException("scheme");
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!(host.equals("api.github.com") || host.equals("github.com") ||
                 host.equals("objects.githubusercontent.com") || host.equals("release-assets.githubusercontent.com")))
                throw new IllegalArgumentException("host");
            HttpURLConnection h=(HttpURLConnection)url.openConnection();
            h.setInstanceFollowRedirects(false); h.setConnectTimeout(10000); h.setReadTimeout(15000);
            h.setRequestProperty("Accept","application/vnd.github+json");
            h.setRequestProperty("User-Agent","NetHUD-Update/606");
            int status=h.getResponseCode();
            if(status>=300 && status<400) {
                String location=h.getHeaderField("Location"); h.disconnect();
                if(location==null) throw new IllegalArgumentException("redirect");
                url=new URL(url,location); continue;
            }
            if(status!=200) { h.disconnect(); throw new java.io.IOException("HTTP "+status); }
            long length=h.getContentLengthLong();
            if(length>limit) { h.disconnect(); throw new IllegalArgumentException("length"); }
            try(InputStream in=h.getInputStream(); java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()) {
                byte[] buffer=new byte[16384]; int n;
                while((n=in.read(buffer))!=-1) {
                    if(out.size()+n>limit) throw new IllegalArgumentException("stream limit");
                    out.write(buffer,0,n);
                }
                return out.toByteArray();
            } finally { h.disconnect(); }
        }
        throw new IllegalArgumentException("redirect limit");
    }
    static void cancel() { if("downloading".equals(operation.get())) cancelDownload=true; }
    static String fetchApk(Context c,String address,File file,long expectedSize) throws Exception {
        URL url=new URL(address);
        for(int hop=0;hop<5;hop++) {
            if(!"https".equals(url.getProtocol())) throw new IllegalArgumentException("scheme");
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!(host.equals("github.com") || host.equals("objects.githubusercontent.com") ||
                 host.equals("release-assets.githubusercontent.com"))) throw new IllegalArgumentException("host");
            HttpURLConnection h=(HttpURLConnection)url.openConnection();
            h.setInstanceFollowRedirects(false); h.setConnectTimeout(10000); h.setReadTimeout(15000);
            h.setRequestProperty("User-Agent","NetHUD-Update/606");
            int status=h.getResponseCode();
            if(status>=300 && status<400) {
                String location=h.getHeaderField("Location"); h.disconnect();
                if(location==null) throw new IllegalArgumentException("redirect");
                url=new URL(url,location); continue;
            }
            if(status!=200) { h.disconnect(); throw new java.io.IOException("HTTP "+status); }
            if(h.getContentLengthLong()>MAX_APK || h.getContentLengthLong()>expectedSize) {
                h.disconnect(); throw new IllegalArgumentException("length");
            }
            MessageDigest digest=MessageDigest.getInstance("SHA-256"); long total=0; int lastPercent=-1;
            try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(file)) {
                byte[] buffer=new byte[16384]; int n;
                while((n=in.read(buffer))!=-1) {
                    if(cancelDownload) throw new java.io.IOException("cancelled");
                    total+=n;
                    if(total>MAX_APK || total>expectedSize) throw new IllegalArgumentException("stream limit");
                    out.write(buffer,0,n); digest.update(buffer,0,n);
                    int percent=(int)(total*100/expectedSize);
                    if(percent!=lastPercent) {
                        lastPercent=percent;
                        prefs(c).edit().putInt("progress",percent).apply();
                        state(c,"downloading");
                    }
                }
                out.getFD().sync();
            } finally { h.disconnect(); }
            if(total!=expectedSize) throw new IllegalArgumentException("size mismatch");
            return hex(digest.digest());
        }
        throw new IllegalArgumentException("redirect limit");
    }
    static void download(Activity c) {
        if(!operation.compareAndSet("idle","downloading")) return;
        if(!prefs(c).getString("expected","").isEmpty()) { operation.set("idle"); return; }
        String version=prefs(c).getString("available","");
        if(!newer(version,installedVersion(c))) { operation.set("idle"); return; }
        Context app=c.getApplicationContext();
        cancelDownload=false; state(app,"downloading");
        EXEC.execute(() -> {
            File file=new File(app.getFilesDir(),"update-verified.apk");
            try {
                String name="NetHUD-"+version+"-release.apk";
                String sums=new String(fetch(prefs(app).getString("sum_url",""),MAX_SUMS,false),java.nio.charset.StandardCharsets.UTF_8);
                if(cancelDownload) throw new java.io.IOException("cancelled");
                String expected=UpdateRules.checksum(sums,name);
                if(expected==null) throw new IllegalArgumentException("checksum entry");
                String digest=prefs(app).getString("digest","");
                if(!digest.isEmpty() && !expected.equals(digest.substring(7).toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("digest mismatch");
                String actual=fetchApk(app,prefs(app).getString("apk_url",""),file,prefs(app).getLong("size",-1));
                if(!expected.equals(actual)) throw new IllegalArgumentException("checksum mismatch");
                if(cancelDownload) throw new java.io.IOException("cancelled");
                prefs(app).edit().putString("verified_hash",expected).apply();
                verifyPackage(app,file,version);
                state(app,"ready");
            } catch(Exception e) {
                file.delete(); prefs(app).edit().remove("verified_hash").apply();
                state(app,UpdateRules.failureState(e,cancelDownload));
            } finally { cancelDownload=false; finishOperation(app); }
        });
    }
    static String hex(byte[] bytes) {
        StringBuilder s=new StringBuilder();
        for(byte b:bytes) s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }
    static void verifyPackage(Context c,File file,String version) throws Exception {
        PackageManager pm=c.getPackageManager();
        PackageInfo candidate=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo current=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(candidate==null || candidate.signingInfo==null || current.signingInfo==null) throw new IllegalArgumentException("signature absent");
        if(!"com.nethud.app".equals(candidate.packageName) || !candidate.packageName.equals(current.packageName)) throw new IllegalArgumentException("package");
        if(candidate.getLongVersionCode()<=current.getLongVersionCode() || !version.equals(candidate.versionName)) throw new IllegalArgumentException("version");
        Signature[] wanted=current.signingInfo.getApkContentsSigners(), actual=candidate.signingInfo.getApkContentsSigners();
        if(wanted.length!=1 || actual.length!=1 || !Arrays.equals(wanted[0].toByteArray(),actual[0].toByteArray())) throw new IllegalArgumentException("signer");
        String cert=hex(MessageDigest.getInstance("SHA-256").digest(actual[0].toByteArray()));
        String installedCert=hex(MessageDigest.getInstance("SHA-256").digest(wanted[0].toByteArray()));
        String expectedHash=prefs(c).getString("verified_hash","");
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new java.io.FileInputStream(file)) {
            byte[] buf=new byte[16384]; int n; while((n=in.read(buf))!=-1) sha.update(buf,0,n);
        }
        if(!UpdateRules.candidate(candidate.packageName,candidate.versionName,version,current.versionName,
                candidate.getLongVersionCode(),current.getLongVersionCode(),hex(sha.digest()),expectedHash,
                cert,installedCert,PIN)) throw new IllegalArgumentException("candidate validation");
    }
    static void install(Activity c) {
        String currentState=prefs(c).getString("state","");
        if(!"ready".equals(currentState) && !"install_failed".equals(currentState)) return;
        if(!operation.compareAndSet("idle","installing")) return;
        if(!prefs(c).getString("expected","").isEmpty()) { operation.set("idle"); return; }
        try {
            if(!c.getPackageManager().canRequestPackageInstalls()) {
                permissionPending=true;
                operation.set("idle");
                state(c,"permission");
                c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+c.getPackageName())));
                return;
            }
        } catch(Exception e) { permissionPending=false; operation.set("idle"); state(c,"error"); return; }
        Context app=c.getApplicationContext();
        state(app,"installing");
        EXEC.execute(() -> installWorker(app));
    }
    static void resumePermission(Activity c) {
        int decision=UpdateFlow.permissionReturn(permissionPending,
                prefs(c).getString("state",""),c.getPackageManager().canRequestPackageInstalls());
        permissionPending=false;
        if(decision==UpdateFlow.NONE) return;
        state(c,"ready");
        if(decision==UpdateFlow.CONTINUE) install(c);
    }
    private static void clearExpected(Context c) {
        prefs(c).edit().remove("expected").remove("expected_code").remove("session_id").apply();
    }
    private static void installWorker(Context c) {
        File file=new File(c.getFilesDir(),"update-verified.apk");
        String version=prefs(c).getString("available","");
        android.content.pm.PackageInstaller installer=c.getPackageManager().getPackageInstaller();
        int id=-1;
        try {
            verifyPackage(c,file,version);
            PackageInfo candidate=c.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),0);
            if(candidate==null) throw new IllegalArgumentException("missing package metadata");
            long expectedCode=candidate.getLongVersionCode();
            android.content.pm.PackageInstaller.SessionParams params=new android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            params.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            id=installer.createSession(params);
            final int sessionId=id;
            Intent callback=new Intent(c,UpdateResultReceiver.class).setAction("com.nethud.app.UPDATE_RESULT").setPackage(c.getPackageName());
            PendingIntent pending=PendingIntent.getBroadcast(c,id,callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
            try(android.content.pm.PackageInstaller.Session session=installer.openSession(id);
                InputStream input=new java.io.FileInputStream(file)) {
                UpdateSessionWriter.transfer(input,file.length(),new UpdateSessionWriter.Session() {
                    public java.io.OutputStream open(long length) throws Exception { return session.openWrite("base.apk",0,length); }
                    public void fsync(java.io.OutputStream stream) throws Exception { session.fsync(stream); }
                    public void commit() throws Exception {
                        if(!prefs(c).edit().putString("expected",version).putLong("expected_code",expectedCode)
                                .putInt("session_id",sessionId).commit()) throw new IllegalStateException("cannot persist expected update");
                        state(c,"awaiting_user");
                        session.commit(pending.getIntentSender());
                    }
                    public void abandon() { try { session.abandon(); } catch(Exception ignored) { } }
                });
            }
        } catch(Exception e) {
            if(id>=0) try { installer.abandonSession(id); } catch(Exception ignored) { }
            clearExpected(c);
            state(c,"error");
        } finally { finishOperation(c); }
    }
    static void reconcile(Context c) {
        String expected=prefs(c).getString("expected","");
        long code=prefs(c).getLong("expected_code",-1);
        if(expected.isEmpty() || code<1) return;
        try {
            PackageInfo current=c.getPackageManager().getPackageInfo(c.getPackageName(),0);
            if(current.getLongVersionCode()>=code && expected.equals(current.versionName)) {
                clearExpected(c);
                clearAvailable(c);
                state(c,"installed");
            }
        } catch(Exception ignored) { }
    }
    static boolean expectedSession(Context c,int id) {
        return id>=0 && id==prefs(c).getInt("session_id",-1) && !prefs(c).getString("expected","").isEmpty();
    }
    static void result(Context c,int id,int status,Intent confirm) {
        if(!expectedSession(c,id)) return;
        if(status==android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if(confirm==null) { clearExpected(c); state(c,"install_failed"); return; }
            try { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(confirm); }
            catch(Exception e) { clearExpected(c); state(c,"install_failed"); }
        } else if(status==android.content.pm.PackageInstaller.STATUS_SUCCESS) {
            reconcile(c);
        } else {
            clearExpected(c);
            state(c,"install_failed");
        }
    }
}
