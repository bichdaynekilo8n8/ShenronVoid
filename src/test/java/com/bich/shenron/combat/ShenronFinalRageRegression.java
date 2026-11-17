package com.bich.shenron.combat;

/** Standalone Java 21 check for the 45-second fatal-hit recovery timeline. */
public final class ShenronFinalRageRegression {
    private ShenronFinalRageRegression() { }

    public static void main(String[] args) {
        check(RealityRules.RAGE_TICKS == 900, "rage must last 900 world ticks");
        check(RealityRules.rageHealth(6400.0F, 0) == 1.0F, "fatal hit must retain one HP");
        check(Math.abs(RealityRules.rageHealth(6400.0F, 20) - 6400.0F/45)<.001F, "one-second recovery");
        check(RealityRules.rageHealth(6400.0F, 450) == 3200.0F, "halfway recovery");
        check(RealityRules.rageHealth(6400.0F, 899) < 6400.0F, "death must not start early");
        check(RealityRules.rageHealth(6400.0F, 900) == 6400.0F, "full recovery ends rage");
        check(RealityRules.rageHealth(6400.0F, 901) == 6400.0F, "recovery cannot overflow");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
