package com.nethud.app;

public final class InstallTimelineSuite {
    static int count;
    static void expect(boolean ok) { if (!ok) throw new AssertionError("case " + (count+1)); count++; }
    public static void main(String[] args) {
        long t = 1_797_900_000_000L;
        InstallTimeline s = new InstallTimeline(t-500000, t);
        expect(InstallTimeline.estimateStart(t+6000,7000,1000)==t);
        expect(InstallTimeline.estimateStart(t,7000,0)==0);
        expect(InstallTimeline.estimateStart(t,7000,9000)==0);
        expect(InstallTimeline.estimateStart(5,7000,3)==0);
        expect(s.describe(true,33,"0.6.6",false,t).contains("недоступна"));
        expect(s.describe(false,33,"0.6.6",true,t).contains("No exit recorded"));
        s.consider(0,16);
        s.consider(t-120001,16);
        s.consider(t+120001,16);
        expect(s.describe(true,34,"0.6.6",true,t).contains("Нет записи"));
        s.consider(t+120000,10);
        expect(s.describe(true,33,"0.6.6",true,t).contains("не различает"));
        expect(s.describe(false,33,"0.6.6",true,t).contains("both updates and user stops"));
        expect(s.describe(false,34,"0.6.6",true,t).contains("unconfirmed"));
        s.consider(t-1529,16);
        s.consider(t+30000,10);
        expect(s.describe(false,34,"0.6.6",true,t).contains("Android reported a package update"));
        expect(s.describe(false,33,"0.6.6",true,t).contains("unconfirmed"));
        expect(s.describe(true,34,"0.6.6",true,t).contains("Код Android 16"));
        expect(!s.describe(true,34,"0.6.6",false,t).contains("Код Android"));
        InstallTimeline fresh = new InstallTimeline(t,t);
        fresh.consider(t,16);
        expect(fresh.describe(true,34,"0.6.6",true,t).contains("Первая установка"));
        expect(new InstallTimeline(1000,0).describe(false,33,"0.6.6",true,0).contains("history unavailable"));
        System.out.println("DEV install timeline: " + count + " PASS");
    }
}
