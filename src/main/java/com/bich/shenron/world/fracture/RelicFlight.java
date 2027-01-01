package com.bich.shenron.world.fracture;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Fixed server tick. Rendering can interpolate samples without making targeting decisions. */
public final class RelicFlight {
    public static final int CHARGE = 9;
    public static final int TIMEOUT = 150;
    public static final int SAMPLE_INTERVAL = 3;
    public static final double CORE_RADIUS = .19;

    public enum Stage { DETECT, CHARGE, FLIGHT, IMPACT, INFUSION, TRANSFORMATION, COMPRESSION, RELEASE, PHASE_1 }

    public record Sample(Vec3 position, Vec3 velocity) {}
    private RelicFlight() {}

    public static Stage stage(double age, boolean hit, GuardianAwakening timeline) {
        if (!hit) return age < 0 ? Stage.DETECT : age < CHARGE ? Stage.CHARGE : Stage.FLIGHT;
        return switch (timeline.stage(age)) {
            case IDLE, RELIC_ACTIVATION -> Stage.IMPACT;
            case ENERGY_INFUSION -> Stage.INFUSION;
            case BODY_TRANSFORMATION -> Stage.TRANSFORMATION;
            case ENERGY_COMPRESSION -> Stage.COMPRESSION;
            case EXPLOSION, AWAKENED_REVEAL -> Stage.RELEASE;
            case COMPLETED -> Stage.PHASE_1;
        };
    }

    public static Sample advance(RelicEnergy energy, Sample sample, Vec3 aim, int age) {
        Vec3 delta = aim.subtract(sample.position());
        double distance = delta.length();
        if (distance < .001) return new Sample(aim, Vec3.ZERO);
        Vec3 forward = delta.scale(1 / distance);
        double clearance = FractureTimeline.smooth(distance, 2, 14);
        Vec3 side = new Vec3(-forward.z, 0, forward.x).normalize();
        double motion = switch (energy) {
            case ABYSSAL -> .10 * Math.sin(age * .40);
            case DESTRUCTION -> .20 * Math.sin(age * .62) + .045 * Math.sin(age * 1.13);
            case ETERNITY -> .23 * Math.sin(age * .26);
        };
        double pitch = switch (energy) {
            case ABYSSAL -> .055 * Math.cos(age * .32);
            case DESTRUCTION -> .073 * Math.cos(age * .55);
            case ETERNITY -> .13 * Math.cos(age * .26);
        };
        Vec3 desired = forward.add(side.scale(clearance * motion)).add(0, clearance * pitch, 0).normalize();
        Vec3 previous = sample.velocity();
        double oldSpeed = previous.length();
        Vec3 heading = oldSpeed < .001 ? desired : steer(previous.scale(1 / oldSpeed), desired, .34 + .16 * (1 - clearance));
        double limit = energy == RelicEnergy.ETERNITY ? 4.3 : energy == RelicEnergy.DESTRUCTION ? 1.92 : 1.59;
        double desiredSpeed = Math.min(limit, Math.sqrt(.9 + 1.8 * distance));
        double speed = Math.clamp(desiredSpeed, Math.max(.23, oldSpeed - .38), oldSpeed + .25);
        Vec3 velocity = heading.scale(speed);
        return new Sample(sample.position().add(velocity), velocity);
    }

    private static Vec3 steer(Vec3 from, Vec3 to, double limit) {
        double dot = Math.clamp(from.dot(to), -1, 1);
        if (dot > Math.cos(limit)) return to;
        Vec3 tangent = to.subtract(from.scale(dot)).normalize();
        if (tangent.lengthSqr() < .001) {
            Vec3 axis = Math.abs(from.y) > .8 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            tangent = axis.subtract(from.scale(axis.dot(from))).normalize();
        }
        return from.scale(Math.cos(limit)).add(tangent.scale(Math.sin(limit)));
    }

    /** Time of contact against a translating target, expressed in the same interval as the block ray. */
    static double contact(Vec3 from, Vec3 to, AABB atEnd, Vec3 targetMotion) {
        var bounds = atEnd.move(targetMotion.scale(-1)).inflate(CORE_RADIUS);
        var relative = to.subtract(targetMotion);
        if (bounds.contains(from)) return 0;
        var hit = bounds.clip(from, relative);
        return hit.isEmpty() ? Double.POSITIVE_INFINITY
                : from.distanceTo(hit.get()) / Math.max(.00001, from.distanceTo(relative));
    }
}
