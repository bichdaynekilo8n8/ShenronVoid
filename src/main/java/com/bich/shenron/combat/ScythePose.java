package com.bich.shenron.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;

/** Skill 32 rigid-body motion in baked Gecko coordinates. */
public final class ScythePose {
    public static final int CHARGE = 120, IMPACT = 136, END = 148;
    public static final double GRIP_Y = 32D / 16, RANGE = 30;
    public static final Vec3 TIP = nativePoint(-88, 25, 0);
    public static final Vec3 INNER_EDGE = nativePoint(-46, 50, 0);
    public static final Vec3 EYE = nativePoint(0, 49, 5);
    private static final double SCALE = 3;
    private static final double GRIP_RADIUS = 7.84;
    private static final double HALF_SWEEP = Math.toRadians(70);
    // The painted cracks and eye sit on the rig's +Z face. Turn it upward
    // and clock the shaft so the hooked tip leads the reversed sweep.
    private static final double BLADE_TILT = Math.toRadians(-92);
    private static final double BLADE_HEADING = Math.atan2(-TIP.x, TIP.y * Math.sin(BLADE_TILT));
    private static final double TIP_HEIGHT = TIP.y * Math.cos(BLADE_TILT);
    // Measured from the baked blade and edge cubes at full size. Keep their
    // entire volume inside the 30-block sphere at elevated lock heights.
    private static final double BLADE_RADIUS = 29.973;
    private static final double BLADE_HALF_HEIGHT = .8;
    private static final Vec3 BLADE_CENTER = nativePoint(-46.75, 52.75, .12);
    private static final Vec3 BLADE_HALF_EXTENTS = new Vec3(41.25, 27.75, 2.32).scale(1D / 16);

    public enum Phase { CHARGE, SLASH, RECOVERY, FINISH }

    public record Frame(Vec3 pivot, Matrix3d rotation, double scale) {
        public Vec3 world(Vec3 local) {
            double x = local.x * scale, y = local.y * scale, z = local.z * scale;
            return pivot.add(rotation.m00() * x + rotation.m10() * y + rotation.m20() * z,
                    rotation.m01() * x + rotation.m11() * y + rotation.m21() * z,
                    rotation.m02() * x + rotation.m12() * y + rotation.m22() * z);
        }

        public Vec3 local(Vec3 world) {
            Vec3 d = world.subtract(pivot);
            return new Vec3(d.x * rotation.m00() + d.y * rotation.m01() + d.z * rotation.m02(),
                    d.x * rotation.m10() + d.y * rotation.m11() + d.z * rotation.m12(),
                    d.x * rotation.m20() + d.y * rotation.m21() + d.z * rotation.m22()).scale(1 / scale);
        }

        public AABB bladeBounds() {
            Vec3 center = world(BLADE_CENTER);
            return new AABB(center, center).inflate(
                    projectedExtent(rotation.m00(), rotation.m10(), rotation.m20()),
                    projectedExtent(rotation.m01(), rotation.m11(), rotation.m21()),
                    projectedExtent(rotation.m02(), rotation.m12(), rotation.m22()));
        }

        private double projectedExtent(double x, double y, double z) {
            return scale * (Math.abs(x) * BLADE_HALF_EXTENTS.x
                    + Math.abs(y) * BLADE_HALF_EXTENTS.y + Math.abs(z) * BLADE_HALF_EXTENTS.z);
        }
    }

    private ScythePose() { }

    public static Phase phase(double age) {
        if (age < 0 || age >= END) return Phase.FINISH;
        if (age < CHARGE) return Phase.CHARGE;
        return age < IMPACT ? Phase.SLASH : Phase.RECOVERY;
    }

    public static double cut(double age) {
        return ShenronSwordRules.between(age, CHARGE, IMPACT);
    }

    /** Normalized angular speed of the quintic sweep. */
    public static double speed(double age) {
        double u = Math.clamp((age - CHARGE) / (IMPACT - CHARGE), 0, 1);
        double v = 4 * u * (1 - u);
        return v * v;
    }

    static double angularTravelBound(double from, double to) {
        double peak = Math.clamp((CHARGE + IMPACT) / 2D, from, to);
        return 2 * HALF_SWEEP * (to - from) * 1.875 / (IMPACT - CHARGE) * speed(peak);
    }

    public static double formation(double age) { return ShenronSwordRules.between(age, 0, 32); }
    public static double opacity(double age) { return 1 - ShenronSwordRules.between(age, IMPACT, END); }
    public static double damage(double maxHp) { return Math.min(Float.MAX_VALUE, 100 + Math.max(0, maxHp) * .25); }
    public static Vec3 nativePoint(double x, double y, double z) { return new Vec3(-x / 16, y / 16 + GRIP_Y, z / 16); }

    public static Frame sample(Vec3 anchor, float yaw, double age) {
        return sample(anchor, yaw, age, .5);
    }

    public static Frame sample(Vec3 anchor, float yaw, double age, double cutHeight) {
        double ready = ShenronSwordRules.between(age, 24, 108);
        double height = 3.5 + (Math.clamp(cutHeight, -29, 29) - 3.5) * ready;
        double verticalLimit = Math.abs(height) + BLADE_HALF_HEIGHT;
        double reachScale = Math.min(1, Math.sqrt(RANGE * RANGE - verticalLimit * verticalLimit) / BLADE_RADIUS);
        double scale = SCALE * formation(age) * reachScale;
        double radius = GRIP_RADIUS * reachScale;
        // At yaw 0, a viewer facing Shenron from +Z sees +X on their right.
        double heading = -Math.toRadians(yaw) + HALF_SWEEP - Math.toRadians(28) * (1 - ready)
                - 2 * HALF_SWEEP * cut(age);
        Vec3 pivot = anchor.add(radius * Math.sin(heading), height - TIP_HEIGHT * scale, radius * Math.cos(heading));
        return new Frame(pivot, new Matrix3d().rotationY(heading + BLADE_HEADING).rotateX(BLADE_TILT), scale);
    }
}
