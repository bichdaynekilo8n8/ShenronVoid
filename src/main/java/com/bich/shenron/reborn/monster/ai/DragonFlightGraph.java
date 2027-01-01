package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.world.EternityArenaLayout;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Strategic geometry is cached. A selected arc still has to pass the live swept envelope. */
final class DragonFlightGraph {
    private static final double TAU = Math.PI * 2;
    enum Ring { OUTER, INNER, HIGH, ESCAPE }
    enum Leg { PATROL, APPROACH, PURSUIT, ATTACK_PASS, DETOUR }
    record Plan(Vec3 waypoint, Vec3 look, Leg leg, Ring ring) {}

    private final Vec3 center;
    private final double radius, top, towerRadius;
    private final List<AABB> obstacles;
    private final Vec3[][] nodes;
    private Leg leg = Leg.PATROL;
    private int direction, flank;
    private long reconsiderAt, rerouteUntil;
    private Plan last;

    DragonFlightGraph(Vec3 center, double radius, EternityArenaLayout layout) {
        this.center = center;
        this.radius = radius;
        towerRadius = layout == null ? EternityArenaLayout.DEFAULT_TOWER_RADIUS * radius / EternityArenaLayout.DEFAULT_RADIUS
                : layout.towerRadius();
        top = layout == null ? center.y + 28 : layout.highest();
        obstacles = layout == null ? List.of() : layout.towers().stream().map(EternityArenaLayout.Tower::envelope).toList();
        nodes = new Vec3[][]{ring(32, r(Ring.OUTER), center.y + 16), ring(24, r(Ring.INNER), center.y + 16),
                ring(20, r(Ring.HIGH), top + 8), ring(16, r(Ring.ESCAPE), center.y + 20)};
    }

    double scale() { return radius / (double)EternityArenaLayout.LEGACY_RADIUS; }

    private double r(Ring value) {
        double s = scale();
        return switch (value) {
            case OUTER -> Math.min(radius - 20, Math.max(towerRadius + 29, 158 * s));
            case INNER -> Math.min(towerRadius - 22, 68 * s);
            case HIGH -> Math.min(radius - 22, Math.max(23, 94 * s));
            case ESCAPE -> Math.min(radius - 20, 198 * s);
        };
    }

    private Vec3[] ring(int count, double r, double height) {
        var result = new Vec3[count];
        for (int i = 0; i < count; i++) result[i] = point(i * TAU / count, Math.max(8, r),
                height + Math.sin(i * TAU * 3 / count) * (height > top ? 2 : 4));
        return result;
    }

    private Vec3 point(double angle, double r, double y) {
        return new Vec3(center.x + r * Math.cos(angle), y, center.z + r * Math.sin(angle));
    }

    Vec3[] nodes(Ring ring) { return nodes[ring.ordinal()].clone(); }
    /** Short arc interpolation with continuous tangents at adjacent node boundaries. */
    static Vec3 hermite(Vec3 a, Vec3 b, Vec3 tangentA, Vec3 tangentB, double u) {
        double u2 = u * u, u3 = u2 * u;
        return a.scale(2 * u3 - 3 * u2 + 1).add(tangentA.scale(u3 - 2 * u2 + u))
                .add(b.scale(3 * u2 - 2 * u3)).add(tangentB.scale(u3 - u2));
    }

    private Vec3 sample(Ring ring, double angle) {
        var path = nodes[ring.ordinal()];
        double index = angle * path.length / TAU;
        int whole = (int)Math.floor(index);
        int n = path.length;
        var a = path[Math.floorMod(whole, n)];
        var b = path[Math.floorMod(whole + 1, n)];
        var ta = b.subtract(path[Math.floorMod(whole - 1, n)]).scale(.5);
        var tb = path[Math.floorMod(whole + 2, n)].subtract(a).scale(.5);
        return hermite(a, b, ta, tb, index - whole);
    }

    private double angle(Vec3 position) { return Math.atan2(position.z - center.z, position.x - center.x); }

    private static Vec3 horizontal(Vec3 direction) { return direction.multiply(1, 0, 1).normalize(); }

    static int orbitDirection(Vec3 radial, Vec3 velocity, int stable) {
        if (stable != 0) return stable;
        double cross = radial.x * velocity.z - radial.z * velocity.x;
        return cross < 0 ? -1 : 1;
    }

    boolean allowedToCast() { return leg == Leg.ATTACK_PASS || leg == Leg.PURSUIT; }
    boolean preparationWindow() { return leg != Leg.PATROL; }
    String state() { return leg + "/" + direction + "/" + flank; }

    void lost(long now) {
        flank = flank == 0 ? 1 : -flank;
        rerouteUntil = now + 23;
        reconsiderAt = 0;
        last = null;
    }

    void handoff() {
        reconsiderAt = 0;
        last = null;
    }

    Plan choose(EnderDragon dragon, FlightEnvelope world, FlightPose pose, DomainAwareness arena,
                Perception.Contact target, Vec3 defend, int phase, long now) {
        var level = (net.minecraft.server.level.ServerLevel)dragon.level();
        Vec3 here = dragon.position();
        Vec3 heading = dragon.getDeltaMovement();
        if (heading.horizontalDistanceSqr() < .025) heading = Perception.front(dragon);
        direction = orbitDirection(here.subtract(center), heading, direction);
        if (last != null && now < reconsiderAt) return last;
        reconsiderAt = now + State.interval(phase) + 1;
        if (target == null) {
            double lead = Math.clamp(heading.horizontalDistance() * 14 + 8, 12, 25);
            var point = sample(Ring.INNER, angle(here) + direction * lead / Math.max(22, r(Ring.INNER)));
            point = atClearance(level, arena, point, 16);
            return set(point, point, Leg.PATROL, Ring.INNER);
        }

        Vec3 aim = target.pos;
        if (target.visible) {
            aim = aim.add(MovementPredictor.lead(target.memory, here, 9, 12, phase == 1 ? .35 : phase == 2 ? .7 : 1));
        }
        double range = here.subtract(aim).horizontalDistance();
        Vec3 away = horizontal(here.subtract(aim));
        if (away.lengthSqr() < .01) away = horizontal(heading).scale(-1);
        if (flank == 0) flank = away.yRot((float)(Math.PI / 2)).dot(heading) >= 0 ? 1 : -1;
        double angle = !target.visible ? .8 : range < 17 ? 1.15 : target.angle < -.2 ? .78 : .34;
        double standoff = target.wings ? 12 : range < 18 ? 23 : 15;
        double clearance = range > 35 ? 11 : 9;
        if (defend != null && defend.distanceToSqr(target.pos) < 40 * 40) {
            angle = Math.max(angle, .6);
            if (defend.distanceToSqr(aim) > 13 * 13)
                away = horizontal(away.lerp(horizontal(defend.subtract(aim)), .42));
        }
        Leg pursuit = !target.visible || range > 38 ? Leg.APPROACH
                : range < 29 && target.angle > .25 ? Leg.ATTACK_PASS : Leg.PURSUIT;
        Vec3 preferred = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            int side = attempt == 1 ? -flank : flank;
            double turn = attempt == 2 ? angle + .7 : angle;
            var point = aim.add(away.yRot((float)(side * turn)).scale(standoff));
            double y = target.wings ? aim.y + 5 : aim.y + clearance;
            point = atClearance(level, arena, new Vec3(point.x, y, point.z), clearance);
            if (preferred == null) preferred = point;
            Vec3 delta = point.subtract(here);
            Vec3 probe = here.add(MovementPredictor.limit(delta, 13));
            var toward = FlightPose.level(FlightController.yaw(delta));
            if (edge(world, here, pose, probe, toward)) {
                flank = side;
                return set(point, target.pos, pursuit, Ring.INNER);
            }
        }
        // The local route planner tries a low detour before a blocked course can request height.
        if (now < rerouteUntil) {
            var lift = arena.constrain(here.add(horizontal(heading).scale(8)).add(0, 9, 0), level);
            if (edge(world, here, pose, lift, pose)) return set(lift, target.pos, Leg.DETOUR, Ring.HIGH);
        }
        return set(preferred, target.pos, pursuit, Ring.INNER);
    }

    private Plan set(Vec3 point, Vec3 look, Leg next, Ring ring) {
        leg = next;
        return last = new Plan(point, look, next, ring);
    }

    private static Vec3 atClearance(net.minecraft.server.level.ServerLevel level, DomainAwareness arena,
                                    Vec3 requested, double clearance) {
        Vec3 point = arena.constrain(requested, level);
        var pos = net.minecraft.core.BlockPos.containing(point);
        if (!com.bich.shenron.world.ChunkAvailability.hasChunk(level, pos)) return point;
        int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                pos.getX(), pos.getZ());
        return arena.constrain(new Vec3(point.x, Math.max(point.y, ground + clearance), point.z), level);
    }

    private boolean edge(FlightEnvelope world, Vec3 from, FlightPose a, Vec3 to, FlightPose b) {
        return global(from, to) && world.sweep(from, a, to, b, false) && world.spanClear(from, a, to, b);
    }

    boolean global(Vec3 from, Vec3 to) {
        for (AABB obstacle : obstacles) {
            var padded = obstacle.inflate(7, 3, 7);
            if (padded.contains(from) && !obstacle.contains(from)
                    && to.distanceToSqr(obstacle.getCenter()) > from.distanceToSqr(obstacle.getCenter())) continue;
            if (padded.contains(from) || padded.contains(to) || padded.clip(from, to).isPresent()) return false;
        }
        return true;
    }

}
