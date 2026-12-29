package com.bich.shenron.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The native curse uses an axis-aligned volume, including its horizontal corners. */
public final class AreaCurseRules {
    public static final double HALF_WIDTH = 15;
    public static final int CHARGE_REMAINING = 28;
    public static final int IMPACT_REMAINING = 16;
    public static final int WINDUP_TICKS = CHARGE_REMAINING - IMPACT_REMAINING;

    private AreaCurseRules() {}

    public static AABB bounds(Vec3 center, double casterHeight) {
        return new AABB(center.x - HALF_WIDTH, center.y - HALF_WIDTH, center.z - HALF_WIDTH,
                center.x + HALF_WIDTH, center.y + casterHeight + HALF_WIDTH, center.z + HALF_WIDTH);
    }
}
