package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.world.EternityArenaLayout;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Strategic geometry is cached. A selected arc still has to pass the live swept envelope. */
final class DragonFlightGraph {
    private static final double TAU = Math.PI * 2;
    enum Ring { OUTER, INNER, HIGH, ESCAPE }
    enum Leg { PATROL, OBSERVE, APPROACH, ATTACK_PASS, EXIT, CLIMB, REJOIN }
    record Plan(Vec3 waypoint, Vec3 look, Leg leg, Ring ring) {}

    private final Vec3 center;
    private final double radius, top, towerRadius;
    private final List<AABB> obstacles;
    private final Vec3[][] nodes;
    private final Vec3[] attack, passages, landings;
    private final long[] rejected = new long[Ring.values().length];
    private Ring orbit = Ring.INNER;
    private Leg leg = Leg.PATROL;
    private int direction;
    private long nextPlan, arcUntil, stageSince, choiceSince, checkAfter;
    private Vec3 entry, strike, exit, committedLook;
    private Plan last;

    DragonFlightGraph(Vec3 center, double radius, EternityArenaLayout layout) {
        this.center = center;
        this.radius = radius;
        towerRadius = layout == null ? 112 * radius / 256 : layout.towerRadius();
        top = layout == null ? center.y + 75 : layout.highest();
        obstacles = layout == null ? List.of() : layout.towers().stream().map(EternityArenaLayout.Tower::envelope).toList();
        nodes = new Vec3[][]{ring(32, r(Ring.OUTER), center.y + 43), ring(24, r(Ring.INNER), center.y + 33),
                ring(20, r(Ring.HIGH), top + 19), ring(16, r(Ring.ESCAPE), center.y + 54)};
        attack = ring(12, Math.max(25, 48 * scale()), center.y + 18);
        passages = new Vec3[10];
        double passageY = layout != null && !layout.compact() ? center.y + 32 : top + 18;
        for (int i = 0; i < passages.length; i++) passages[i] = point((i + .5) * TAU / passages.length,
                towerRadius, passageY);
        landings = ring(8, Math.max(21, 30 * scale()), center.y + 14);
    }

    double scale() { return radius / 256; }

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
    Vec3[] attack() { return attack.clone(); }
    Vec3[] passages() { return passages.clone(); }
    Vec3[] landings() { return landings.clone(); }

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

    boolean allowedToCast() { return leg == Leg.ATTACK_PASS; }
    boolean preparationWindow() { return leg==Leg.OBSERVE || leg==Leg.APPROACH; }
    boolean leaving() { return leg == Leg.EXIT || leg == Leg.CLIMB || leg == Leg.REJOIN; }
    String state() { return leg + "/" + orbit + "/" + direction; }

    void lost(long now) {
        rejected[orbit.ordinal()] = now + 100;
        change(Leg.REJOIN, now);
        nextPlan = arcUntil = checkAfter = 0;
    }

    void handoff(Vec3 here, Vec3 velocity, Vec3 facing, long now) {
        Vec3 ahead = horizontal(velocity.lengthSqr() < .04 ? facing : velocity);
        exit = here.add(ahead.scale(38)).add(0, 11, 0);
        if (!inside(exit)) exit = here.add(ahead.scale(22)).add(0, 15, 0);
        nextPlan = now + 120;
        change(Leg.EXIT, now);
    }

    private void change(Leg next, long now) {
        leg = next;
        stageSince = now;
        last = null;
    }

    Plan choose(EnderDragon dragon, FlightEnvelope world, FlightPose pose, Perception.Contact target,
                int crystals, boolean recovering, long now) {
        Vec3 here = dragon.position();
        Vec3 motion = dragon.getDeltaMovement();
        var heading = motion.horizontalDistanceSqr() > .02 ? motion : Perception.front(dragon);
        direction = orbitDirection(here.subtract(center), heading, direction);
        if (recovering && leg == Leg.ATTACK_PASS) handoff(here, motion, heading, now);
        if (leg == Leg.APPROACH && (near(here, entry, 8) || passed(here, entry, strike))) change(Leg.ATTACK_PASS, now);
        if (leg == Leg.ATTACK_PASS && (near(here, strike, 8) || passed(here, strike, exit) || now - stageSince > 100))
            change(Leg.EXIT, now);
        if (leg == Leg.APPROACH && now - stageSince > Math.max(130, (long)(radius * .82))) lost(now);
        if (leg == Leg.EXIT && (exit == null || near(here, exit, 9) || now - stageSince > 105)) change(Leg.CLIMB, now);
        if (leg == Leg.CLIMB && (here.y >= center.y + 26 || now - stageSince > 55)) change(Leg.REJOIN, now);
        if (leg == Leg.REJOIN && now - stageSince > 35) change(Leg.PATROL, now);
        if (leg == Leg.PATROL && target != null && now >= nextPlan && !recovering) change(Leg.OBSERVE, now);

        if (leg == Leg.OBSERVE && now - stageSince > 22) {
            if (target != null && planPass(dragon, world, pose, target, heading, crystals, now)) change(Leg.APPROACH, now);
            else {
                nextPlan = now + 34;
                change(Leg.PATROL, now);
            }
        }
        if (leg == Leg.APPROACH || leg == Leg.ATTACK_PASS || leg == Leg.EXIT) {
            var fixed = leg == Leg.APPROACH ? entry : leg == Leg.ATTACK_PASS ? strike : exit;
            if (fixed != null && inside(fixed)) return new Plan(fixed,
                    leaving() || committedLook == null ? fixed : committedLook, leg, orbit);
            change(Leg.CLIMB, now);
        }
        if (last != null && now < checkAfter) return last;
        checkAfter = now + 5;
        Ring ideal = crystals >= 5 ? Ring.OUTER : crystals > 0 ? Ring.INNER : Ring.INNER;
        if (r(Ring.INNER) < 28) ideal = Ring.HIGH;
        // Avoid orbit transitions on every crystal event and while the current passage is unloaded.
        if (now >= arcUntil) {
            orbit = ideal;
            arcUntil = now + 90;
        }
        double radial = here.subtract(center).horizontalDistance();
        if (orbit == Ring.OUTER && radial < towerRadius + 19 || orbit == Ring.INNER && radial > towerRadius - 19) {
            double scaledAngle = angle(here) / TAU * passages.length - .5;
            int next = Math.floorMod(direction > 0 ? (int)Math.ceil(scaledAngle - .14)
                    : (int)Math.floor(scaledAngle + .14), passages.length);
            Vec3 gap = passages[next];
            Vec3 exitSide = gap.add(horizontal(gap.subtract(center)).scale(orbit == Ring.OUTER ? 26 : -26));
            Vec3 step = here.add(MovementPredictor.limit(exitSide.subtract(here), 30));
            if (edge(world, here, pose, step, levelToward(pose, step.subtract(here))))
                return last = new Plan(exitSide, target == null ? gap : target.pos, Leg.REJOIN, orbit);
        }
        Ring[] options = {orbit, Ring.HIGH, Ring.INNER, Ring.OUTER, Ring.ESCAPE};
        double a = angle(here);
        double lookAhead = Math.clamp(motion.horizontalDistance() * 17 + 9, 11, 32);
        Vec3 gaze = target == null ? null : target.pos;
        for (var ring : options) {
            if (now < rejected[ring.ordinal()] || ring == Ring.INNER && r(ring) < 27) continue;
            Vec3 goal = sample(ring, a + direction * lookAhead / Math.max(22, r(ring)));
            if (leg == Leg.CLIMB) goal = goal.add(0, 5, 0);
            Vec3 step = here.add(MovementPredictor.limit(goal.subtract(here), 29));
            if (goal.subtract(here).horizontalDistanceSqr() > 4 && near(here, goal, 40)
                    && horizontal(goal.subtract(here)).dot(horizontal(heading)) < -.65) continue;
            if (!edge(world, here, pose, step, levelToward(pose, step.subtract(here)))) continue;
            orbit = ring;
            return last = new Plan(goal, gaze == null ? goal : gaze, leg, ring);
        }
        // Keep moving in the current direction inside loaded space. A* can recover the orbit.
        Vec3 step = here.add(horizontal(heading).scale(10)).add(0, 4, 0);
        if (!inside(step) || !edge(world, here, pose, step, levelToward(pose, step.subtract(here)))) {
            step = here.add(0, 8, 0);
            if (!inside(step) || !edge(world, here, pose, step, pose)) step = sample(Ring.HIGH, a + direction * .15);
        }
        return last = new Plan(step, step, Leg.REJOIN, Ring.HIGH);
    }

    private boolean planPass(EnderDragon d, FlightEnvelope world, FlightPose pose, Perception.Contact target,
                             Vec3 heading, int crystals, long now) {
        Vec3 here = d.position();
        if (now < choiceSince + 14 || here.distanceToSqr(target.pos)>DomainAwareness.APPROACH*DomainAwareness.APPROACH) return false;
        choiceSince = now;
        Vec3 observed = target.pos;
        boolean centralLanding = crystals == 0 && observed.subtract(center).horizontalDistanceSqr() < 22 * 22;
        int attempts = centralLanding ? landings.length : attack.length;
        double base = Math.max(center.y + (centralLanding ? 11 : 13), observed.y + (target.wings ? 3.5 : 9));
        Vec3 anchor = new Vec3(observed.x, base, observed.z);
        double index = angle(here) / TAU * attempts;
        for (int k = 0; k < Math.min(4, attempts); k++) {
            int i = Math.floorMod((int)Math.round(index) + direction * k, attempts);
            Vec3 directionIn = horizontal(center.subtract(centralLanding ? landings[i] : attack[i]));
            Vec3 before = anchor.subtract(directionIn.scale(33)).add(0, 11, 0);
            Vec3 after = anchor.add(directionIn.scale(40)).add(0, 14, 0);
            if (!inside(before) || !inside(after) || !inside(anchor)
                    || horizontal(before.subtract(here)).dot(horizontal(heading)) < -.45) continue;
            if (!global(before, anchor) || !global(anchor, after)) continue;
            var onPass = levelToward(pose, directionIn);
            if (!edge(world, before, onPass, anchor, onPass) || !edge(world, anchor, onPass, after, onPass)) continue;
            Vec3 probe = here.add(MovementPredictor.limit(before.subtract(here), 34));
            if (!edge(world, here, pose, probe, levelToward(pose, probe.subtract(here)))) continue;
            entry = before;
            strike = anchor;
            exit = after;
            committedLook = observed;
            nextPlan = now + 135;
            return true;
        }
        return false;
    }

    private boolean edge(FlightEnvelope world, Vec3 from, FlightPose a, Vec3 to, FlightPose b) {
        return global(from, to) && world.sweep(from, a, to, b, false) && world.spanClear(from, a, to, b);
    }

    boolean global(Vec3 from, Vec3 to) {
        for (AABB obstacle : obstacles) {
            var padded = obstacle.inflate(EternityArenaLayout.HALF_SPAN, 3, EternityArenaLayout.HALF_SPAN);
            if (padded.contains(from) && !obstacle.contains(from)
                    && to.distanceToSqr(obstacle.getCenter()) > from.distanceToSqr(obstacle.getCenter())) continue;
            if (padded.contains(from) || padded.contains(to) || padded.clip(from, to).isPresent()) return false;
        }
        return true;
    }

    private boolean inside(Vec3 p) { return p.subtract(center).horizontalDistanceSqr() <= (radius - 17) * (radius - 17); }
    private static boolean near(Vec3 at, Vec3 p, double r) { return p != null && at.distanceToSqr(p) <= r * r; }
    private static boolean passed(Vec3 at, Vec3 p, Vec3 next) {
        return p != null && next != null && near(at, p, 22) && at.subtract(p).dot(next.subtract(p)) > 0;
    }
    private static FlightPose levelToward(FlightPose current, Vec3 delta) {
        return delta.horizontalDistanceSqr() < .1 ? current : FlightPose.level(FlightController.yaw(delta));
    }
}
