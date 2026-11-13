package com.bich.shenron.client.event;

/** Client display names; phase selection must come from the same bossbar owner. */
public final class ShenronPhaseHudLabels {
    private ShenronPhaseHudLabels() { }

    public static String title(int phase, boolean finalRage) {
        if (finalRage) return "SOVEREIGN - FINAL RAGE";
        return switch (phase) {
            case 2 -> "SHENRON - PHASE II";
            case 3 -> "SHENRON - PHASE III";
            case 4 -> "LINDVER - PHASE IV";
            case 5 -> "SOVEREIGN - PHASE V";
            default -> "SHENRON - PHASE I";
        };
    }
}
