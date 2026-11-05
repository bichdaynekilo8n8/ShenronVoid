package com.bich.shenron.temporal;

/** Dependency-free regression checks, run by ./gradlew temporalClockTest and check. */
public final class TemporalClockTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        for (long start : new long[]{0, 1, 127, 1_000_000L}) {
            long end = start + TemporalClock.DURATION;
            int activeTicks=0, slowSteps=0, bossSteps=0;
            for (long time=start; time<=end; time++) {
                if (TemporalClock.active(time, end)) {
                    activeTicks++; bossSteps+=3;
                    if (TemporalClock.advances(time)) slowSteps++;
                }
            }
            check(activeTicks==240, "field duration must be 240 real server ticks");
            check(bossSteps==720, "boss budget must be 720 simulation steps");
            check(slowSteps==120, "regional budget must be 120 simulation steps");
            check(!TemporalClock.active(end, end), "expiration must have no extra terminal step");
            check(!TemporalClock.active(start-1, end), "future activation is not active");
        }
        check(!TemporalClock.active(0,0), "no field at world start");
        check(TemporalClock.contains(36,0,0), "inclusive 36-block boundary");
        check(TemporalClock.contains(0,-36,0), "sphere includes vertical radius");
        check(!TemporalClock.contains(36.0001,0,0), "outside boundary");
        check(!TemporalClock.contains(26,26,0), "sphere must not become an AABB");
        System.out.println("TemporalClockTest: PASS (duration, tick budgets, parity, expiration, sphere)");
    }
}
