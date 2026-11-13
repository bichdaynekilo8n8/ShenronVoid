package com.bich.shenron.combat;

/** Skill 34's server-tick, area and escrow contract; independent of world state. */
public final class AbsoluteCommandRules {
    public static final int COMMAND_COUNT = 10;
    public static final int CAST_TICKS = 100;
    public static final int PENALTY_TICKS = 600;
    public static final double HALF_WIDTH = 64.0D;
    private AbsoluteCommandRules() { }

    public static boolean inside(double dx, double dz) {
        return Double.isFinite(dx) && Double.isFinite(dz)
                && Math.abs(dx) <= HALF_WIDTH && Math.abs(dz) <= HALF_WIDTH;
    }

    public static float healthEscrow(float maximumHealth, float currentHealth) {
        if (!Float.isFinite(maximumHealth) || !Float.isFinite(currentHealth)
                || maximumHealth <= 0 || currentHealth <= 1) return 0;
        return Math.min(maximumHealth * 0.5F, Math.max(0.0F, currentHealth - 1.0F));
    }
}
