package com.bich.shenron.combat;

/** Standalone Java 21 check for the 20-second fatal-hit recovery timeline. */
public final class ShenronFinalRageRegression {
    private ShenronFinalRageRegression() { }

    public static void main(String[] args) {
        check(RealityRules.RAGE_TICKS == 400, "rage must last 400 world ticks");
        check(RealityRules.rageHealth(6400.0F, 0) == 1.0F, "fatal hit must retain one HP");
        check(RealityRules.rageHealth(6400.0F, 20) == 320.0F, "one-second recovery");
        check(RealityRules.rageHealth(6400.0F, 200) == 3200.0F, "halfway recovery");
        check(RealityRules.rageHealth(6400.0F, 399) < 6400.0F, "death must not start early");
        check(RealityRules.rageHealth(6400.0F, 400) == 6400.0F, "full recovery ends rage");
        check(RealityRules.rageHealth(6400.0F, 401) == 6400.0F, "recovery cannot overflow");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
