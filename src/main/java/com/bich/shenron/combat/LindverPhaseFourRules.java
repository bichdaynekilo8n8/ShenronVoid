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

    /** A missing owner can load asynchronously; 30 seconds is the bounded grace. */
    public static boolean orphanExpired(int missingTicks) { return missingTicks >= 600; }

    /** Never grant a replacement more HP/armor than the recorded encounter. */
    public static float restoredVitality(float recorded, float ceiling, float floor) {
        if (!Float.isFinite(recorded) || !Float.isFinite(ceiling) || ceiling < floor)
            return floor;
        return Math.max(floor, Math.min(ceiling, recorded));
    }
}
