package com.bich.shenron.combat;

import net.minecraft.world.phys.Vec3;

/** Deterministic shape and flight parameters shared by the swept collider and renderer. */
public final class AirSlashBarrageProfile {
    public static final int COUNT = 18;
    public static final double RANGE = 42;
    static final double BODY_RADIUS = .22;
    static final double BROAD_RADIUS = .94;

    private AirSlashBarrageProfile() {}

    public static double scale(int slot) { return .88 + (slot * 7 % 11) * .025; }

    public static double speed(int slot) {
        // The small spread retains the same fourteen-step maximum flight lifespan.
        return 3.2 + ((slot * 7 % 17) - 12) * .007;
    }

    static Vec3[] lanes(Vec3 heading, int slot) {
        double yaw = Math.atan2(heading.x, heading.z);
        Vec3 across = new Vec3(Math.cos(yaw), 0, -Math.sin(yaw));
        double s = scale(slot);
        // The shoulders trail the cutting ridge in the plane of flight.
        Vec3 shoulders = heading.scale(-.19 * s), middle = heading.scale(-.024 * s);
        return new Vec3[]{heading.scale(.032 * s), shoulders.add(across.scale(-.55 * s)),
                shoulders.add(across.scale(.55 * s)), middle.add(across.scale(-.31 * s)),
                middle.add(across.scale(.31 * s))};
    }
}
