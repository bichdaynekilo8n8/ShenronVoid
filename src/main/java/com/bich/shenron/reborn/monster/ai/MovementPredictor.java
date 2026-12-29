package com.bich.shenron.reborn.monster.ai;

import net.minecraft.world.phys.Vec3;

final class MovementPredictor {
    private MovementPredictor() {}

    static Vec3 limit(Vec3 v, double cap) {
        return v.lengthSqr() > cap*cap ? v.normalize().scale(cap) : v;
    }

    static Vec3 lead(CombatMemory.Profile p, Vec3 origin, double ticks, double horizon, double learning) {
        double t = Math.clamp(ticks, 0, horizon);
        Vec3 v = limit(new Vec3(p.vx, p.vy, p.vz), 2.4);
        Vec3 a = limit(new Vec3(p.ax, p.ay, p.az), .085);
        // Shorten extrapolation during a reversal. A sudden dodge must be able to beat a lock.
        t *= 1 - Math.min(.55, 3.5*a.length() + Math.max(0,-v.dot(a)));
        Vec3 radial = new Vec3(p.x - origin.x, 0, p.z - origin.z).normalize();
        Vec3 flank = new Vec3(-radial.z, 0, radial.x).scale(p.dodge*learning*Math.min(t*.14, 1.5));
        return limit(v.scale(t*.88).add(a.scale(.24*t*t)).add(flank), Math.min(17, t*2.2));
    }
}
