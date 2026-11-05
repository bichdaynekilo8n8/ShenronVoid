package com.bich.shenron.temporal;

/** Synced offset for mod entities whose authored animations use absolute world timestamps. */
public interface TemporalClockOwner {
    long temporalOffset();
    void temporalOffset(long value);
}
