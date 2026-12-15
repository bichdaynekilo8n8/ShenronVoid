package com.bich.shenron.client.event;

public final class ShenronPhaseHudLabels {
    private ShenronPhaseHudLabels() {}
    public static String title(int phase, boolean finalRage) { return phase == 4 ? "Lindver" : "Shenron"; }
    public static final String SURVIVE = "hud.shenronvoid.survive";
}
