package com.bich.shenron.world.fracture;

import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Continuous presentation curve. The server clock remains the source of progression. */
public final class RelicVisualPath {
    private RelicVisualPath() {}

    private static final int[] HEARTBEATS = {5, 37, 66, 92, 115, 135, 153, 169, 183, 196};

    public static boolean heartbeat(int age) {
        return java.util.Arrays.binarySearch(HEARTBEATS, age) >= 0;
    }

    public static double heartbeatPulse(double age) {
        for (int mark : HEARTBEATS) if (age >= mark && age < mark + 9)
            return smooth(age, mark, mark + 2) * (1 - smooth(age, mark + 2, mark + 9));
        return 0;
    }

    public static Vec3 absorption(RelicEnergy energy, Vec3 origin, Vec3 target, double age) {
        double lift = smooth(age, 4, 78);
        double u = smooth(age, 120, 210);
        if (energy == RelicEnergy.DESTRUCTION) u *= .38 + .62*u;
        if (energy == RelicEnergy.ETERNITY)
            u = Math.clamp(u + .068 * Math.sin(u*Math.TAU*3) * Math.sin(u*Math.PI), 0, 1);
        double arc = Math.sin(u*Math.PI);
        var horizontal = target.subtract(origin).multiply(1,0,1).normalize();
        var across = new Vec3(-horizontal.z,0,horizontal.x);
        double turn = u * Math.TAU * (energy == RelicEnergy.ABYSSAL ? 1 : energy == RelicEnergy.DESTRUCTION ? 1.6 : .7);
        double side = arc * Math.sin(turn) * (energy == RelicEnergy.ETERNITY ? 2.6 : 1.8);
        return origin.add(0,lift*(energy == RelicEnergy.ETERNITY ? 3.4 : 1.48),0).lerp(target,u)
                .add(0,arc*(energy == RelicEnergy.DESTRUCTION ? 1.28 : 2.45),0).add(across.scale(side));
    }

    public static Vec3 claim(Vec3 from, Vec3 target, double age) {
        double u = smooth(age,5,36);
        var axis = target.subtract(from).multiply(1,0,1).normalize();
        return from.lerp(target,u).add(0, .72*Math.sin(Math.PI*u),0)
                .add(new Vec3(axis.z,0,-axis.x).scale(.31*Math.sin(u*Math.TAU)*Math.sin(u*Math.PI)));
    }

    public static Vec3 channelHead(RelicEnergy energy, Vec3 hand, Vec3 core, double age) {
        return channelPoint(energy, hand, core, channelTravel(age, false));
    }

    public static Vec3 channelPoint(RelicEnergy energy, Vec3 hand, Vec3 core, double progress) {
        double t = Math.clamp(progress, 0, 1);
        Vec3 axis = core.subtract(hand);
        Vec3 side = new Vec3(-axis.z, 0, axis.x).normalize();
        double span = Math.min(8, axis.length());
        double arc = Math.sin(t * Math.PI);
        return hand.lerp(core, t).add(switch (energy) {
            case ABYSSAL -> side.scale(span * .16 * arc * Math.cos(t * Math.PI))
                    .add(0, span * .16 * arc, 0);
            case DESTRUCTION -> side.scale(span * -.11 * arc)
                    .add(0, span * .105 * arc * (1.2 - .9 * t), 0);
            case ETERNITY -> side.scale(span * .23 * arc * Math.cos(t * Math.TAU))
                    .add(0, span * .29 * arc, 0);
        });
    }

    public static Vec3 convergence(RelicEnergy energy, Vec3 center, double age, double lag) {
        int i = energy.ordinal();
        double sample = age - lag;
        double angle = sample * (i == 1 ? .139 : i == 2 ? -.089 : .099) + i * Math.TAU / 3;
        double radius = (.19 + smooth(sample, 20, 47) * 2.97) * (1 - .98 * smooth(sample, 71, 105));
        return center.add(radius * Math.cos(angle), radius * .49 * Math.sin(angle * 1.3), radius * Math.sin(angle));
    }

    public static double channelTravel(double age, boolean cancel) {
        return cancel ? 1 - smooth(age, 0, 12) : smooth(age, 51, 100);
    }
}
