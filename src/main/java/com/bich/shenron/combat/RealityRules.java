package com.bich.shenron.combat;

/** Pure arithmetic shared by damage reversal and the one-shot final-rage timeline. */
public final class RealityRules {
    public static final int INVERSION_TICKS=140, RAGE_TICKS=900, RAGE_PLAYBACK=3;
    public static final int RAGE_ABSOLUTE_START = LindverUltimateLaserRules.TOTAL_TICKS + 4;
    public static final int RAGE_CELESTIAL_EARLIEST = RAGE_ABSOLUTE_START
            + (ShenronPhase5AbsoluteAnnihilation.CHARGE_TICKS + RAGE_PLAYBACK - 1) / RAGE_PLAYBACK
            + ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS + 2;
    public static final int RAGE_CELESTIAL_LATEST = RAGE_TICKS - CelestialRules.END - 2;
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
    /** Linear recovery over the complete forty-five-second last stand. */
    public static float rageHealth(float maximumHealth, double elapsed) {
        if (!Float.isFinite(maximumHealth) || maximumHealth <= 0.0F) return 1.0F;
        return Math.max(1.0F, maximumHealth * rageProgress(elapsed));
    }
    public static int ragePlayback(String skill) {
        return switch(skill) {
            // These executors advance from Goal ticks, so every release/hit frame is retained.
            case "INHERITED_SLASH","AIR_SLASH_BARRAGE","GIANT_ARROW","RADIAL_SLASH",
                 "PHASE3_BEAM","ABSORPTION_PUNISH","ABSOLUTE_ANNIHILATION",
                 "VOID_TELEPORT","DARK_METEOR","ABYSS_NOVA","COUNTER_BURST" -> RAGE_PLAYBACK;
            default -> 1; // World-clock channels/entities retain their own synchronized timeline.
        };
    }
    public static final int DARK_METEOR_CAST = 48;
    public static final int DARK_METEOR_FALL = 8;

    public static int darkMeteorImpactRemaining(int slot) {
        return 20 - slot * 7;
    }

    public static int darkMeteorTicksToImpact(int slot, int remaining) {
        return Math.max(0, remaining - darkMeteorImpactRemaining(slot));
    }
    public static boolean rageWindow(int elapsed, int castTicks, int playback, int tailTicks) {
        return RAGE_TICKS - elapsed >= (castTicks + Math.max(1,playback) - 1) / Math.max(1,playback) + tailTicks;
    }
    public static boolean rageAbsoluteWindow(int elapsed, int remainingCharge) {
        return elapsed >= RAGE_ABSOLUTE_START && elapsed + (remainingCharge + RAGE_PLAYBACK - 1) / RAGE_PLAYBACK
                + ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS + 2 <= RAGE_CELESTIAL_LATEST;
    }

    public static boolean rageLindverWindow(int elapsed) {
        // Leave the original 160-tick beam room to finish before the planet starts.
        return elapsed + LindverUltimateLaserRules.TOTAL_TICKS + 2 <= RAGE_CELESTIAL_EARLIEST;
    }
    public static int ragePower(String skill) {
        return switch(skill) {
            case "CELESTIAL_ANNIHILATION" -> 6;
            case "ABSOLUTE_ANNIHILATION" -> 5;
            case "LINDVER_SHADOW_ULTIMATE" -> 4;
            case "GIANT_SWORD","GIANT_SHADOW","METEOR_SHOWER","THUNDERSTORM","ABYSS_VORTEX",
                 "INJURY_PUNCH","THROAT_GRAB","ABYSS_SCYTHE","PHASE3_BEAM" -> 3;
            case "VOID_TELEPORT","RANDOM_TELEPORT" -> 1;
            default -> 2;
        };
    }
    public static int restoreRageTicks(int elapsed,int savedDuration) {
        int duration=savedDuration>0?savedDuration:400;
        return (int)Math.round(Math.clamp(elapsed/(double)duration,0,1)*RAGE_TICKS);
    }
    public static boolean special(String name) {
        return switch(name) {
            // Only these two skills carry the special marker in id23_note.txt.
            // Other casts retain their own HP/lifecycle/technical eligibility rules.
            case "ABSOLUTE_COMMAND","REALITY_INVERSION" -> true;
            default -> false;
        };
    }
}
