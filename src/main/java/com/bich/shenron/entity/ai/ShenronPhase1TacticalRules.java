package com.bich.shenron.entity.ai;

/** Pure, deterministic priority scoring for the four original Phase-1 attacks. */
public final class ShenronPhase1TacticalRules {
    private ShenronPhase1TacticalRules() { }

    public enum Action { VOID_SLASH, ABYSS_STRIKE, VOID_PULSE, PHASE1_HEAL }

    public static Action select(double distance, double height, double missingHealth,
                                double shieldRatio, boolean healReady, boolean blocking,
                                boolean moving, int dodges, Action previous) {
        if (!Double.isFinite(distance) || !Double.isFinite(height)
                || !Double.isFinite(missingHealth) || !Double.isFinite(shieldRatio))
            return Action.VOID_PULSE;

        int slash = distance <= 4.0D && Math.abs(height) <= 2.0D ? 95 : 5;
        int strike = 65 + (blocking ? 55 : 0) + (dodges >= 2 ? 55 : 0)
                + (moving && distance <= 16.0D ? 15 : 0);
        int pulse = distance >= 12.0D || height > 2.0D ? 130
                : distance > 4.0D ? 95 : 25;
        int heal = healReady && missingHealth >= 0.10D
                ? (missingHealth >= 0.5D ? 200
                : missingHealth >= 0.3D ? 145
                : missingHealth >= 0.2D && shieldRatio < 0.4D ? 125 : 50)
                : Integer.MIN_VALUE;
        if (previous == Action.ABYSS_STRIKE) strike -= 24;
        if (previous == Action.VOID_PULSE) pulse -= 20;
        if (previous == Action.VOID_SLASH) slash -= 12;
        if (heal >= Math.max(slash, Math.max(strike, pulse))) return Action.PHASE1_HEAL;
        if (strike >= slash && strike >= pulse) return Action.ABYSS_STRIKE;
        if (pulse >= slash) return Action.VOID_PULSE;
        return Action.VOID_SLASH;
    }
}
