package com.nethud.app;

public final class UpdateRulesSuite {
    private static int checks;
    private static void check(boolean value) { checks++; if(!value) throw new AssertionError("case "+checks); }
    public static void main(String[] args) {
        String pin="a7000661ff986d80d5732a651a4101cb1ac76c00c68b0d19a013891c86c4179e";
        String hash="b".repeat(64), bad="c".repeat(64);
        check(UpdateRules.stable("v0.6.6"));
        check(!UpdateRules.stable("v0.6.6-rc1"));
        check(!UpdateRules.stable("dev0.6.6"));
        check(UpdateRules.newer("0.6.6","0.6.5"));
        check(UpdateRules.newer("0.6.7","0.6.6"));
        check(!UpdateRules.newer("0.6.6","0.6.6"));
        check(!UpdateRules.newer("0.6.5","0.6.6"));
        check(!UpdateRules.newer("0.6.7","0.6.7"));
        check(!UpdateRules.newer("0.6.5","0.6.7"));
        check(!UpdateRules.newer("999999999999999999999.0.0","0.6.7"));
        check(UpdateRules.due(true,86400000L,0));
        check(!UpdateRules.due(true,86399999L,0));
        check(!UpdateRules.due(false,86400000L,0));
        check(UpdateRules.shouldCheck(false,true,1,0));
        check(!UpdateRules.shouldCheck(false,false,86400000L,0));
        check(UpdateRules.notifyVersion("0.6.6","0.6.5"));
        check(!UpdateRules.notifyVersion("0.6.6","0.6.6"));
        check(UpdateRules.installedExpected("0.6.6","0.6.6"));
        check(!UpdateRules.installedExpected("0.6.6","0.6.5"));
        check("offline".equals(UpdateRules.failureState(new java.net.UnknownHostException(),false)));
        check("error".equals(UpdateRules.failureState(new java.io.IOException("HTTP 500"),false)));
        check("cancelled".equals(UpdateRules.failureState(new java.io.IOException(),true)));
        String base="https://github.com/papadone/netHud/releases/download/v0.6.6/";
        check(UpdateRules.assetUrls("v0.6.6",base+"NetHUD-0.6.6-release.apk",base+"SHA256SUMS"));
        check(!UpdateRules.assetUrls("v0.6.6",base+"NetHUD-0.6.6-dev.apk",base+"SHA256SUMS"));
        check(!UpdateRules.assetUrls("v0.6.6","https://evil.example/a.apk",base+"SHA256SUMS"));
        String name="NetHUD-0.6.6-release.apk";
        check(hash.equals(UpdateRules.checksum(hash+"  "+name+"\n",name)));
        check(UpdateRules.checksum(hash+"  "+name+"\n"+bad+"  "+name+"\n",name)==null);
        check(UpdateRules.checksum("invalid  "+name+"\n",name)==null);
        check(UpdateRules.candidate("com.nethud.app","0.6.6","0.6.6","0.6.5",606,605,hash,hash,pin,pin,pin));
        check(UpdateRules.candidate("com.nethud.app","0.6.7","0.6.7","0.6.6",607,606,hash,hash,pin,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app.dev","0.6.6","0.6.6","0.6.5",606,605,hash,hash,pin,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app","0.6.6","0.6.6","0.6.6",606,606,hash,hash,pin,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app","0.6.5","0.6.5","0.6.6",605,606,hash,hash,pin,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app","0.6.6","0.6.6","0.6.5",606,605,bad,hash,pin,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app","0.6.6","0.6.6","0.6.5",606,605,hash,hash,bad,pin,pin));
        check(!UpdateRules.candidate("com.nethud.app","0.6.6","0.6.7","0.6.5",606,605,hash,hash,pin,pin,pin));
        System.out.println("Update rules: "+checks+" PASS");
    }
}
