package com.bich.shenron.combat;

import net.minecraft.world.phys.Vec3;

/** Right-arm chain shared by the Gecko pose, grab contact and passenger attachment. */
public final class ThroatGrabPose {
    public static final int DURATION = 115, CATCH = 5, THROW = 105;
    private static final String[] CHAIN = {"root", "pelvis", "waist", "body", "chest",
            "right_shoulder", "right_arm", "right_elbow", "right_forearm", "right_wrist", "right_hand"};
    private ThroatGrabPose() {}

    public record Joint(String name, float pitch, float yaw, float roll) {}
    public record Frame(Joint[] joints, float weight) {}

    public static Frame sample(double age) {
        double reach = ease(age, 0, CATCH);
        double lift = ease(age, CATCH + 2, 37);
        double wind = ease(age, 91, 101);
        double throwArm = ease(age, 100, THROW);
        double recover = 1 - ease(age, 106, DURATION);
        double loading = wind * (1 - throwArm);
        double clench = Math.sin(age * .64) * ease(age, 10, 21) * (1 - wind);
        double twist = (-5 * reach + 7 * lift - 24 * loading + 22 * throwArm) * recover;
        double torso = (10 * reach - 16 * lift - 6 * loading + 20 * throwArm) * recover;
        Joint[] joints = {
                joint(CHAIN[0], 0, 0, 0), joint(CHAIN[1], 0, 0, 0), joint(CHAIN[2], 0, 0, 0),
                joint(CHAIN[3], torso, twist, 0), joint(CHAIN[4], 0, 0, 0),
                joint(CHAIN[5], 0, 0, 0),
                joint(CHAIN[6], (72 * reach + 27 * lift + 9 * loading - 7 * throwArm) * recover,
                        (32 * reach - 4 * lift + 14 * loading - 15 * throwArm) * recover, -5 * reach * recover),
                joint(CHAIN[7], (12 * reach + 12 * lift + 32 * loading - 20 * throwArm) * recover, 0, 0),
                joint(CHAIN[8], 0, 0, 0),
                joint(CHAIN[9], (7 * reach + 7 * clench - 12 * throwArm) * recover, 0, 0),
                joint(CHAIN[10], 0, 0, (4 * reach + 5 * clench) * recover),
                joint("neck", -torso * .35, -twist * .4, 0),
                joint("head", -torso * .65 - 7 * lift * recover, -twist * .6, 0),
                joint("left_shoulder", 0, 0, 0),
                joint("left_arm", (24 * reach + 13 * loading - 27 * throwArm) * recover, -11 * reach * recover, -16 * reach * recover),
                joint("left_elbow", (45 * reach - 26 * throwArm) * recover, 0, 0),
                joint("left_forearm", 0, 0, 0), joint("left_wrist", 0, 0, 0), joint("left_hand", 0, 0, 0)
        };
        return new Frame(joints, (float) (ease(age, 0, 3) * (1 - ease(age, 108, DURATION))));
    }

    public static Vec3 palm(Vec3 origin, float yaw, float scale, double age) {
        return CastingSockets.shenron(origin, yaw, scale, "throat_grab", age,
                CastingSockets.Socket.PALM_R).point();
    }

    public static double throatHeight(net.minecraft.world.entity.LivingEntity victim) {
        return Math.max(victim.getBbHeight() * .65, victim.getEyeHeight() - victim.getBbHeight() * .085);
    }

    public static double ease(double age, double from, double to) {
        double t = Math.clamp((age - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Joint joint(String name, double pitch, double yaw, double roll) {
        return new Joint(name, (float) Math.toRadians(pitch), (float) Math.toRadians(yaw), (float) Math.toRadians(roll));
    }
}
