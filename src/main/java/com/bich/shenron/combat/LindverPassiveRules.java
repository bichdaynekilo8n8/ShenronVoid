package com.bich.shenron.combat;

import java.util.UUID;

/** Deterministic passive rules shared by server events and regression tests. */
public final class LindverPassiveRules {
    private LindverPassiveRules() { }

    public static boolean firstHitOfCast(long castSequence, long rewardedSequence) {
        return castSequence > 0L && castSequence > rewardedSequence;
    }

    /** One mark per caster/target server tick even for split physical/Void hits. */
    public static int nextMark(int stacks, long expiresAt, long lastHitTick,
                               UUID previousCaster, UUID caster, long now) {
        if (caster == null || (caster.equals(previousCaster) && lastHitTick == now)) return -1;
        if (!caster.equals(previousCaster) || now >= expiresAt) return 1;
        return Math.min(7, Math.max(0, stacks) + 1);
    }

    public static double burstDamage(double maximumHealth, double currentHealth) {
        if (!Double.isFinite(maximumHealth) || !Double.isFinite(currentHealth)) return 0.0D;
        return Math.max(0.0D, maximumHealth - currentHealth) * 0.18D;
    }

    /** Health-only acceleration: shields do not change the missing-HP tier. */
    public static int missingHealthPercent(float health, float maximumHealth) {
        if (!Float.isFinite(health) || !Float.isFinite(maximumHealth)
                || maximumHealth <= 0.0F) return 0;
        double ratio = Math.max(0.0D, Math.min(1.0D, (double) health / maximumHealth));
        return Math.max(0, Math.min(99, (int) Math.floor(100.0D * (1.0D - ratio) + 1.0E-6D)));
    }
}
