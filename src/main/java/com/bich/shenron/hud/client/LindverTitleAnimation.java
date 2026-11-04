package com.bich.shenron.hud.client;

/** Per-boss, monotonic double-precision clock. Independent of packets and game ticks. */
public final class LindverTitleAnimation {
    private long lastNanos;
    private boolean started;
    private double seconds;

    public double advance(long nowNanos, boolean paused) {
        if (!started) {
            started = true;
        } else if (!paused && nowNanos >= lastNanos) {
            seconds += (nowNanos - lastNanos) * 1.0e-9;
        }
        lastNanos = nowNanos;
        return seconds;
    }

    public double seconds() { return seconds; }
}
