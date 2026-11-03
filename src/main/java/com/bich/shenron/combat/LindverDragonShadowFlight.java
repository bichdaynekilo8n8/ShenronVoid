package com.bich.shenron.combat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Skill 13's immutable aim, bounded flight and swept collision math. No game/client dependencies. */
public final class LindverDragonShadowFlight {
    public static final double MAX_DISTANCE = 64.0D;
    // A steady dragon-like pass: 23 blocks/second at 20 TPS. Vanilla dragon speed varies by phase.
    public static final double SPEED = 1.15D;
    public static final int FLIGHT_TICKS = (int) Math.ceil(MAX_DISTANCE / SPEED);

    public record Point(double x, double y, double z) {
        public boolean isFinite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }
    }

    public record Segment(Point from, Point to) { }

    private final Point origin;
    private final Point direction;
    private final Set<UUID> struckVictims = new HashSet<>();
    private double travelled;

    public LindverDragonShadowFlight(Point origin, Point direction) {
        if (origin == null || direction == null || !origin.isFinite() || !direction.isFinite())
            throw new IllegalArgumentException("Non-finite dragon shadow origin/direction");
        double length = Math.hypot(Math.hypot(direction.x, direction.y), direction.z);
        if (!Double.isFinite(length) || length < 1.0E-6D)
            throw new IllegalArgumentException("Invalid dragon shadow direction");
        this.origin = origin;
        this.direction = new Point(direction.x / length, direction.y / length, direction.z / length);
    }

    public Point direction() { return direction; }
    public double travelled() { return travelled; }
    public boolean isFinished() { return travelled >= MAX_DISTANCE; }

    private Point positionAt(double distance) {
        return new Point(origin.x + direction.x * distance,
                origin.y + direction.y * distance, origin.z + direction.z * distance);
    }

    /** Coordinates come from the launch origin, so accumulated floating-point drift cannot steer it. */
    public Segment advance() {
        if (isFinished()) return null;
        Point from = positionAt(travelled);
        travelled = Math.min(MAX_DISTANCE, travelled + SPEED);
        return new Segment(from, positionAt(travelled));
    }

    /** Claim before calling hurt(): re-entrant events and overlapping ticks cannot hit twice. */
    public boolean claimVictim(UUID victim) {
        return victim != null && struckVictims.add(victim);
    }

    public boolean hasStruck(UUID victim) { return struckVictims.contains(victim); }

    /** Raw physical damage, before armor and the mod's existing outgoing-damage events. */
    public static float baseDamage(double targetMaxHealth) {
        if (!Double.isFinite(targetMaxHealth) || targetMaxHealth < 0.0D) targetMaxHealth = 0.0D;
        return (float) Math.min(Float.MAX_VALUE, 30.0D + targetMaxHealth * 0.02D);
    }

    /**
     * Slab test for a finite segment against an AABB. Inflate the victim/block box
     * by the shadow's half extents first (Minkowski sum); this rejects diagonal
     * corners included by the broad-phase swept AABB and prevents tunnelling.
     */
    public static boolean intersects(Segment segment, double minX, double minY, double minZ,
                                      double maxX, double maxY, double maxZ) {
        if (segment == null || segment.from == null || segment.to == null
                || !segment.from.isFinite() || !segment.to.isFinite()
                || !Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)
                || minX > maxX || minY > maxY || minZ > maxZ) return false;
        double enter = 0.0D;
        double exit = 1.0D;
        for (int axis = 0; axis < 3; axis++) {
            double start = axis == 0 ? segment.from.x : axis == 1 ? segment.from.y : segment.from.z;
            double end = axis == 0 ? segment.to.x : axis == 1 ? segment.to.y : segment.to.z;
            double min = axis == 0 ? minX : axis == 1 ? minY : minZ;
            double max = axis == 0 ? maxX : axis == 1 ? maxY : maxZ;
            double delta = end - start;
            if (Math.abs(delta) < 1.0E-12D) {
                if (start < min || start > max) return false;
            } else {
                double a = (min - start) / delta;
                double b = (max - start) / delta;
                enter = Math.max(enter, Math.min(a, b));
                exit = Math.min(exit, Math.max(a, b));
                if (enter > exit) return false;
            }
        }
        return true;
    }
}
