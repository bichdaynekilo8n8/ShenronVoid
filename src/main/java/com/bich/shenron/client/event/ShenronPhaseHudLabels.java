package com.bich.shenron.client.event;

/** Client display names; phase selection must come from the same bossbar owner. */
public final class ShenronPhaseHudLabels {
    private ShenronPhaseHudLabels() { }

    public static String title(int phase, boolean finalRage) {
        return phase == 4 ? "Lindver" : "Shenron";
    }
}
