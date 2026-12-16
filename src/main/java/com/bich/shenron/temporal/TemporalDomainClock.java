package com.bich.shenron.temporal;

/** Real world ticks: four seconds of deceleration, then two seconds completely stopped. */
public final class TemporalDomainClock {
    public static final int CAST = 160, DURATION = 120, RAMP = 80;
    public static final double RADIUS = 128.0D;
    private TemporalDomainClock() { }
    public static boolean active(long now, long start) {
        return start >= 0 && now >= start && now - start < DURATION;
    }
    public static boolean contains(double dx, double dz) { return contains(dx, dz, RADIUS); }
    public static boolean contains(double dx, double dz, double radius) {
        return dx * dx + dz * dz <= radius * radius;
    }
    public static double rate(long age) {
        return age < 0 || age >= DURATION ? 1.0D : Math.max(0, 1.0D - age/(double)RAMP);
    }
    private static double work(long ticks) {
        double n = Math.max(0, Math.min(RAMP, ticks));
        return n - n*(n-1)/(2.0D*RAMP);
    }
    public static boolean advances(long age) {
        if (age < 0 || age >= DURATION) return true;
        return age < RAMP && Math.floor(work(age+1)+.5D) > Math.floor(work(age)+.5D);
    }
    public static boolean shouldSkip(long age,long now,boolean capHalf) {
        return capHalf&&rate(age)>=.5D ? (now&1L)!=0L : !advances(age);
    }
    public static int nextStep(long age, long now, boolean capHalf) {
        for (int wait=1; age+wait<DURATION; wait++) {
            long a=age+wait;
            if (!shouldSkip(a,now+wait,capHalf)) return wait;
        }
        return -1;
    }
}
