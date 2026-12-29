package com.bich.shenron.world.fracture;

public final class DomainTimeline {
    private DomainTimeline() {}

    public enum State {
        PREPARING, FORMING, ACTIVE, COLLAPSING, ABORTED, RECOVERY, CLEANUP, REVEALING, RESTORING;

        boolean visible() { return this == FORMING || this == REVEALING || this == ACTIVE || this == COLLAPSING; }
    }

    static int beat(long age, int duration, int canonical) {
        if (duration <= 0) throw new IllegalArgumentException("Invalid formation duration");
        return (int)(Math.clamp(age, 0L, (long)duration) * canonical / duration);
    }
}
