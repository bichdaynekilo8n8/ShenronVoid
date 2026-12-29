package com.bich.shenron.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Local +X spans the cut and +Z points along the flight, as in the native asset. */
public final class InheritedSlashCut {
    public static final String CLIP = "abyss_strike";
    public static final int RELEASE = 12;
    public static final int DURATION = 22;
    public static final CastingSockets.Socket HAND = CastingSockets.Socket.PALM_R;
    public static final double HALF_SPAN = 1.10;
    public static final double HALF_THICKNESS = .14;
    public static final double HALF_DEPTH = .33;
    private static final Vec3 WORLD_X = new Vec3(1, 0, 0);
    private static final Vec3 WORLD_Y = new Vec3(0, 1, 0);
    private static final Vec3 WORLD_Z = new Vec3(0, 0, 1);

    private InheritedSlashCut() {}

    public record Axes(Vec3 right, Vec3 up, Vec3 forward) {
        public static Axes of(Vec3 direction, float roll) {
            Vec3 forward = direction.normalize();
            double horizontal = forward.horizontalDistance();
            Vec3 right = horizontal < 1e-8
                    ? WORLD_X : new Vec3(forward.z / horizontal, 0, -forward.x / horizontal);
            Vec3 up = forward.cross(right).normalize();
            double angle = Math.toRadians(roll);
            Vec3 rolledRight = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            return new Axes(rolledRight, forward.cross(rolledRight), forward);
        }
    }

    public static double poseAge(double elapsed, int release, int duration) {
        if (elapsed <= release) return elapsed * RELEASE / release;
        return RELEASE + (elapsed - release) * (DURATION - RELEASE) / (duration - release);
    }

    static final class Sweep {
        private static final int SECTIONS = 9;
        private final Vec3 from;
        private final Vec3 to;
        private final Volume hull;
        private final List<Volume> sections = new ArrayList<>(SECTIONS);
        final AABB bounds;

        Sweep(Vec3 from, Vec3 to, Axes cut) {
            this.from = from;
            this.to = to;
            Vec3 travel = to.subtract(from);
            hull = new Volume(from, travel, cut, HALF_SPAN, HALF_THICKNESS, HALF_DEPTH);
            bounds = new AABB(from, to).inflate(hull.radius(WORLD_X), hull.radius(WORLD_Y), hull.radius(WORLD_Z));
            for (int i = 0; i < SECTIONS; i++) {
                double lo = -1 + 2.0 * i / SECTIONS;
                double hi = -1 + 2.0 * (i + 1) / SECTIONS;
                double inner = lo * hi <= 0 ? 0 : Math.min(Math.abs(lo), Math.abs(hi));
                double outer = Math.max(Math.abs(lo), Math.abs(hi));
                // Enclose each span of the OBJ's swept-back contour with a thin collision section.
                double leading = edge(inner);
                double trailing = Math.min(edge(outer) - depth(outer), edge(inner) - depth(inner));
                double backEdgeMinimum = .98;
                if (inner <= backEdgeMinimum && outer >= backEdgeMinimum)
                    trailing = Math.min(trailing, edge(backEdgeMinimum) - depth(backEdgeMinimum));
                Vec3 center = from.add(cut.right.scale((lo + hi) * .5 * HALF_SPAN))
                        .add(cut.forward.scale((leading + trailing) * .5));
                sections.add(new Volume(center, travel, cut, HALF_SPAN / SECTIONS,
                        HALF_THICKNESS * taper(inner), (leading - trailing) * .5));
            }
        }

        Contact contact(AABB box) {
            if (!bounds.intersects(box.inflate(1e-8)) || Double.isNaN(hull.entry(box))) return null;
            Volume first = null;
            double earliest = Double.POSITIVE_INFINITY;
            for (Volume section : sections) {
                double fraction = section.entry(box);
                if (fraction < earliest) {
                    earliest = fraction;
                    first = section;
                }
            }
            if (first == null) return null;
            return new Contact(earliest, from.lerp(to, earliest), first.point(box, earliest), first.normal);
        }

        private static double edge(double x) {
            return .323 - .62 * Math.pow(x, 1.85);
        }

        private static double taper(double x) {
            return Math.pow(1 - x * x, .72);
        }

        private static double depth(double x) {
            return .315 * taper(x);
        }
    }

    private static final class Volume {
        private record Axis(Vec3 vector, double speed, double radius) {}
        private final Vec3 origin;
        private final Vec3 travel;
        private final Axes cut;
        private final double width, height, depth;
        private final List<Axis> limits = new ArrayList<>(15);
        private Vec3 normal;

        Volume(Vec3 origin, Vec3 travel, Axes cut, double width, double height, double depth) {
            this.origin = origin;
            this.travel = travel;
            this.cut = cut;
            this.width = width;
            this.height = height;
            this.depth = depth;
            Vec3[] local = {cut.right, cut.up, cut.forward};
            for (Vec3 axis : local) add(axis);
            for (Vec3 world : new Vec3[]{WORLD_X, WORLD_Y, WORLD_Z}) {
                add(world);
                for (Vec3 axis : local) add(world.cross(axis));
            }
        }

        double radius(Vec3 axis) {
            return Math.abs(cut.right.dot(axis)) * width + Math.abs(cut.up.dot(axis)) * height
                    + Math.abs(cut.forward.dot(axis)) * depth;
        }

        private void add(Vec3 axis) {
            if (axis.lengthSqr() > 1e-10) limits.add(new Axis(axis, axis.dot(travel), radius(axis)));
        }

        /** Continuous separating-axis test for a translating, fixed-orientation box. */
        double entry(AABB box) {
            Vec3 gap = box.getCenter().subtract(origin);
            double enter = 0, leave = 1;
            normal = cut.forward.reverse();
            for (Axis axis : limits) {
                Vec3 v = axis.vector;
                double distance = gap.dot(v);
                double extent = axis.radius + .5 * (Math.abs(v.x) * box.getXsize()
                        + Math.abs(v.y) * box.getYsize() + Math.abs(v.z) * box.getZsize());
                if (Math.abs(axis.speed) < 1e-9) {
                    if (Math.abs(distance) > extent) return Double.NaN;
                    continue;
                }
                double a = (distance - extent) / axis.speed;
                double b = (distance + extent) / axis.speed;
                double near = Math.min(a, b);
                if (near > enter) {
                    enter = near;
                    normal = v.normalize().scale(-Math.signum(axis.speed));
                }
                leave = Math.min(leave, Math.max(a, b));
                if (enter > leave) return Double.NaN;
            }
            return enter;
        }

        Vec3 point(AABB box, double fraction) {
            Vec3 center = origin.add(travel.scale(fraction));
            Vec3 point = clamp(box.getCenter(), center);
            // Alternate between the convex volumes to locate their visible contact.
            for (int i = 0; i < 8; i++) point = clamp(InheritedSlashCut.clamp(point, box), center);
            return InheritedSlashCut.clamp(point, box);
        }

        private Vec3 clamp(Vec3 point, Vec3 center) {
            Vec3 offset = point.subtract(center);
            return center.add(cut.right.scale(Math.clamp(offset.dot(cut.right), -width, width)))
                    .add(cut.up.scale(Math.clamp(offset.dot(cut.up), -height, height)))
                    .add(cut.forward.scale(Math.clamp(offset.dot(cut.forward), -depth, depth)));
        }
    }

    private static Vec3 clamp(Vec3 p, AABB box) {
        return new Vec3(Math.clamp(p.x, box.minX, box.maxX), Math.clamp(p.y, box.minY, box.maxY),
                Math.clamp(p.z, box.minZ, box.maxZ));
    }

    record Contact(double fraction, Vec3 center, Vec3 point, Vec3 normal) {}
}
