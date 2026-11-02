package com.bich.shenron.combat;

import java.util.UUID;

/** Pure combat decisions shared by event handlers and unit tests. */
final class LindverCombatRules {
    private static final double NATIVE_ATTACK_DAMAGE = 36.0D;

    private LindverCombatRules() { }

    static boolean barrageBlocksDamage(boolean genericKill, boolean barrageActive) {
        return !genericKill && barrageActive;
    }

    static boolean damageGateActive(boolean hasLastHit, long now, long lastHit,
                                    long interval) {
        long elapsed = now - lastHit;
        return hasLastHit && elapsed >= 0L && elapsed < interval;
    }

    static boolean shouldRetireLinkedAvatar(boolean ownerInPhaseFour,
                                            UUID expectedAvatar, UUID actualAvatar) {
        return !ownerInPhaseFour || expectedAvatar == null
                || !expectedAvatar.equals(actualAvatar);
    }

    static boolean shouldAbortAttackForStun(boolean stunned, int attackMode) {
        return stunned && attackMode != 0;
    }

    static double scaleMeleeBase(double baseDamage, double attackDamage) {
        return baseDamage * Math.max(0.0D, attackDamage) / NATIVE_ATTACK_DAMAGE;
    }

    static boolean timerExpired(long now, long expiry) {
        return now >= expiry;
    }

    static double blackHoleDamageComponent(double totalDamage) {
        return Math.max(0.0D, totalDamage) * 0.5D;
    }

    static double blackHoleCapturedMultiplier(int capturedEnemies) {
        return 1.0D + Math.min(10, Math.max(0, capturedEnemies)) * 0.40D;
    }
}
