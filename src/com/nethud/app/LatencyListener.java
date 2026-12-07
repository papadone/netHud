package com.nethud.app;

public interface LatencyListener {
    void updatePing(
            long latency,
            int targetIndex,
            long generation,
            long attemptId,
            boolean pathReachable,
            String errorClass);
}
