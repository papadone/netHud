package com.nethud.app;

/** Local UI rehearsal. It has no network or PackageInstaller references. */
final class DevUpdateModel {
    private String state="idle";
    private int progress;
    String state() { return state; }
    int progress() { return progress; }
    String available() {
        return state.equals("available") || state.equals("downloading") || state.equals("ready") ? "0.6.7" : "";
    }
    void check() { state="available"; progress=0; }
    void start() { if(state.equals("available") || state.equals("cancelled")) {state="downloading";progress=0;} }
    void step() { if(state.equals("downloading")) {progress=Math.min(100,progress+20);if(progress==100)state="ready";} }
    void cancel() { if(state.equals("downloading"))state="cancelled"; }
    void finish() { if(state.equals("ready"))state="installed"; }
}
