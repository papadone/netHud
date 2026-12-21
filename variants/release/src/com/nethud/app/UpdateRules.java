package com.nethud.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small release policy shared by network, package validation and JVM fixtures. */
final class UpdateRules {
    private static final Pattern TAG=Pattern.compile("v([0-9]+)\\.([0-9]+)\\.([0-9]+)");
    private static final Pattern SUM=Pattern.compile("([a-fA-F0-9]{64})[ \t]+\\*?(NetHUD-[0-9]+\\.[0-9]+\\.[0-9]+-release\\.apk)");
    static boolean stable(String tag) { return TAG.matcher(tag).matches(); }
    static boolean newer(String candidate,String current) {
        Matcher a=TAG.matcher("v"+candidate), b=TAG.matcher("v"+current);
        if(!a.matches() || !b.matches()) return false;
        try {
            for(int i=1;i<=3;i++) {
                long x=Long.parseLong(a.group(i)), y=Long.parseLong(b.group(i));
                if(x!=y) return x>y;
            }
        } catch(NumberFormatException e) { return false; }
        return false;
    }
    static boolean due(boolean enabled,long now,long last) {
        return enabled && now>=last && now-last>=86400000L;
    }
    static boolean shouldCheck(boolean enabled,boolean manual,long now,long last) {
        return manual || due(enabled,now,last);
    }
    static boolean notifyVersion(String version,String lastNotified) {
        return !version.isEmpty() && !version.equals(lastNotified);
    }
    static boolean installedExpected(String expected,String installed) {
        return !expected.isEmpty() && !newer(expected,installed);
    }
    static String failureState(Exception error,boolean cancelled) {
        if(cancelled) return "cancelled";
        if(error instanceof java.net.UnknownHostException) return "offline";
        return "error";
    }
    static boolean assetUrls(String tag,String apk,String sums) {
        if(!stable(tag)) return false;
        String base="https://github.com/papadone/netHud/releases/download/"+tag+"/";
        return apk.equals(base+"NetHUD-"+tag.substring(1)+"-release.apk") && sums.equals(base+"SHA256SUMS");
    }
    static String checksum(String text,String filename) {
        String result=null;
        int occurrences=0;
        for(String line:text.split("\\r?\\n",-1)) {
            if(!line.contains(filename)) continue;
            Matcher m=SUM.matcher(line);
            if(!m.matches() || !filename.equals(m.group(2))) return null;
            result=m.group(1).toLowerCase(java.util.Locale.ROOT);
            occurrences++;
        }
        return occurrences==1?result:null;
    }
    static boolean candidate(String packageName,String version,String expectedVersion,String installedVersion,long code,long installedCode,
                             String actualHash,String expectedHash,String cert,String installedCert,String pin) {
        return "com.nethud.app".equals(packageName) && expectedVersion.equals(version)
            && newer(version,installedVersion) && code>installedCode
            && actualHash.equalsIgnoreCase(expectedHash)
            && cert.equalsIgnoreCase(installedCert) && cert.equalsIgnoreCase(pin);
    }
}
