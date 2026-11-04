package com.bich.shenron.combat;

import java.util.UUID;

/** Encounter identity policy; never controls Lindver combat or vitality. */
public final class LindverPhaseFourRules {
    private LindverPhaseFourRules() {}

    public enum BodyAction { READY, LOAD, CREATE }

    public static BodyAction resolve(boolean hasIdentity, boolean bodyLoaded) {
        if (bodyLoaded) return BodyAction.READY;
        return hasIdentity ? BodyAction.LOAD : BodyAction.CREATE;
    }

    public static boolean canAdvance(boolean phaseFour, UUID expected, UUID dead, boolean receipt) {
        return phaseFour && expected != null && expected.equals(dead) && receipt;
    }
}
