package com.bich.shenron.combat;

/** Pure arithmetic shared by damage reversal and the one-shot final-rage timeline. */
public final class RealityRules {
    public static final int INVERSION_TICKS=140, RAGE_TICKS=400;
    private RealityRules() { }
    public static float reflectedDamage(float original,float reduced) {
        if (!Float.isFinite(original) || !Float.isFinite(reduced)) return 0;
        double result=2D*original-reduced;
        return (float)Math.max(-Float.MAX_VALUE,Math.min(Float.MAX_VALUE,result));
    }
    /** Only nonnegative rate attributes are reflected around their current base value. */
    public static double reflectedRate(double base, double actual) {
        if (!Double.isFinite(base) || !Double.isFinite(actual)) return actual;
        double result = 2.0D * base - actual;
        return Double.isFinite(result) ? Math.max(0.0D, result) : actual;
    }
    public static float rageProgress(double elapsed) { return Double.isNaN(elapsed) ? 0F : (float)Math.max(0,Math.min(1,elapsed/RAGE_TICKS)); }
    /** Five percent of maximum health per second for exactly twenty seconds. */
    public static float rageHealth(float maximumHealth, double elapsed) {
        if (!Float.isFinite(maximumHealth) || maximumHealth <= 0.0F) return 1.0F;
        return Math.max(1.0F, maximumHealth * rageProgress(elapsed));
    }
    public static boolean special(String name) {
        return switch(name) {
            case "ABSOLUTE_COMMAND","REALITY_INVERSION","ABSOLUTE_ANNIHILATION",
                 "CELESTIAL_ANNIHILATION","TEMPORAL_DOMAIN","TEMPORAL_DOMINION",
                 "LINDVER_SHADOW_ULTIMATE","VOID_ANNIHILATION" -> true;
            default -> false;
        };
    }
}
