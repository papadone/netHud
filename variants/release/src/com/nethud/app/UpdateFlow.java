package com.nethud.app;

import java.util.concurrent.atomic.AtomicReference;

/** Small lifecycle decisions used by the Android controller and JVM fixtures. */
final class UpdateFlow {
    static final int NONE=0, READY=1, CONTINUE=2;
    static int permissionReturn(boolean requestedHere,String persistedState,boolean granted) {
        if(requestedHere) return granted?CONTINUE:READY;
        return "permission".equals(persistedState)?READY:NONE;
    }
    static void finish(AtomicReference<String> operation,Runnable repaint) {
        operation.set("idle");
        repaint.run();
    }
    static final class CheckHandle {
        private boolean stopped;
        private boolean applied;
        private final Runnable finished;
        CheckHandle(Runnable finished) { this.finished=finished; }
        synchronized void stop() { if(!applied) stopped=true; }
        synchronized boolean stopped() { return stopped; }
        synchronized boolean apply(Runnable effect) {
            if(stopped) return false;
            applied=true;
            effect.run();
            return true;
        }
        synchronized void finish() { if(finished!=null && !stopped) finished.run(); }
    }
}
