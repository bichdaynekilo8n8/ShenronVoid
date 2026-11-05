package com.bich.shenron.temporal;

/** Pure clock math; game time is NEVER replaced by an entity's accelerated age. */
public final class TemporalClock {
    public static final int DURATION = 240;
    public static final double RADIUS = 36.0;
    private TemporalClock() { }
    public static boolean active(long now, long end) { return end > now && end - now <= DURATION; }
    public static boolean advances(long now) { return (now & 1L) == 0L; }
    public static boolean contains(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS;
    }
}
