package com.bich.shenron.combat;

/** Link policy independent of chunk/event ordering. */
public final class LindverPhaseFourRules {
    private LindverPhaseFourRules() {}
    public static final int OWNER_LOAD_GRACE_TICKS = 200;

    public enum LinkAction { RUN_SHARED_AI, WAIT_FOR_OWNER, RETIRE }

    /** A lookup miss is a loading state, not evidence that the encounter ended. */
    public static LinkAction linkAction(boolean ownerPresent, boolean reciprocalLink,
                                        boolean ownerRegionLoaded, int missingTicks) {
        if (ownerPresent) return reciprocalLink ? LinkAction.RUN_SHARED_AI : LinkAction.RETIRE;
        return ownerRegionLoaded && missingTicks >= OWNER_LOAD_GRACE_TICKS
                ? LinkAction.RETIRE : LinkAction.WAIT_FOR_OWNER;
    }

    public enum BodyAction { READY, LOAD, CREATE, REPLACE }

    public static BodyAction resolve(boolean hasIdentity, boolean bodyLoaded,
                                     boolean savedRegionLoaded, int missingTicks) {
        if (bodyLoaded) return BodyAction.READY;
        if (!hasIdentity) return BodyAction.CREATE;
        // Time alone cannot prove disappearance: entity data must have finished loading.
        return savedRegionLoaded && missingTicks >= 100 ? BodyAction.REPLACE : BodyAction.LOAD;
    }

    public static boolean retireOrphan(int missingTicks, int graceTicks, boolean ownerRegionLoaded) {
        return ownerRegionLoaded && missingTicks >= graceTicks;
    }

    public static float mirroredHealth(float ownerHealth, float bodyMax) {
        if (!Float.isFinite(ownerHealth) || !Float.isFinite(bodyMax) || bodyMax <= 0.0F)
            return 0.0F;
        return Math.max(0.0F, Math.min(ownerHealth, bodyMax));
    }
}
