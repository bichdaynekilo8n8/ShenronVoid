package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.WitherFlight.limit;

/** A single navigation owner. All pursuit points come from accepted sensory samples. */
final class AbyssalMovement {
    enum State { SEARCH, INVESTIGATE, CHASE, INTERCEPT, FLANK, REPOSITION, ANTI_CHEESE, UNSTUCK, ATTACK, RECOVERY }
    State state = State.SEARCH;
    private final Warden boss;
    private long retry, progressAt, nextSearch, checkStep;
    private Vec3 goal, anchor, search, intended;
    private int failures, side = 1, node;
    private Path watched;
    private double speed;

    AbyssalMovement(Warden boss) { this.boss = boss; }

    void stop() {
        boss.getNavigation().stop();
        goal = anchor = intended = null;
        watched = null;
        speed = 0;
        retry = checkStep = 0;
    }

    void changed() {
        stop();
        failures = 0;
        search = null;
        side = (boss.getId() & 1) == 0 ? 1 : -1;
    }

    static boolean stalled(long elapsed, double movedSq, double remainingSq) {
        return stalled(elapsed, movedSq, remainingSq, AbyssalTiming.phase(1).stuckTicks(), false, 0);
    }

    static boolean stalled(long elapsed, double movedSq, double remainingSq, int window,
                           boolean samePath, int advanced) {
        return elapsed >= window && remainingSq > 4 && (movedSq < .36 || samePath && advanced == 0);
    }

    private void failed(AbyssalProfile p) {
        if (p != null) p.failures = Math.min(10, p.failures + 1);
        failures = Math.min(8, failures + 1);
        side *= -1;
        boss.getNavigation().stop();
        goal = anchor = intended = null;
        watched = null;
        state = State.UNSTUCK;
    }

    static State strategy(AbyssalProfile p, Vec3 here, long now, boolean lured, boolean recovery,
                          boolean surrounded, int failures) {
        if (failures > 0) return State.UNSTUCK;
        if (lured) return State.INVESTIGATE;
        if (p == null || !p.fresh(now)) return State.SEARCH;
        if (recovery) return State.RECOVERY;
        Vec3 offset = p.last.subtract(here);
        double range = offset.horizontalDistance();
        if (surrounded || range < 1.9 || range < 4 && p.counterTiming > .35) return State.REPOSITION;
        if (offset.y > 3 || p.pillar > 1.5) return State.ANTI_CHEESE;
        if (p.obstructed || p.shield > 1.25 || p.recent(AbyssalProfile.Signal.SHIELD, now, 8)) return State.FLANK;
        if (p.camping > 3 || p.pressure(now) > .6 && range < 7) return State.ANTI_CHEESE;
        double outward = p.velocity.x * offset.x + p.velocity.z * offset.z;
        double across = p.velocity.z * offset.x - p.velocity.x * offset.z;
        if (range > 3.5 && p.certainty(now) > .2 && (outward > .09 * range || Math.abs(across) > .11 * range))
            return State.INTERCEPT;
        if (range > 6 && p.ranged > p.melee + .6) return State.FLANK;
        return State.CHASE;
    }

    static Vec3 objective(State state, Vec3 here, Vec3 target, Vec3 predicted, int side, int failures) {
        Vec3 radial = target.subtract(here).multiply(1, 0, 1).normalize();
        if (radial.lengthSqr() < .01) radial = new Vec3(1, 0, 0);
        Vec3 tangent = new Vec3(-radial.z, 0, radial.x).scale(side);
        double range = target.subtract(here).horizontalDistance();
        return switch (state) {
            case UNSTUCK -> here.add(tangent.scale(2.4 + failures % 3)).subtract(radial.scale(failures % 2 + .5));
            case FLANK -> here.add(radial.scale(Math.max(0, range - 1.2))).add(tangent.scale(Math.min(4, range * .75)));
            case INTERCEPT -> predicted;
            case ANTI_CHEESE -> new Vec3(target.x, here.y, target.z).subtract(radial.scale(4)).add(tangent.scale(2.2));
            case REPOSITION -> here.subtract(radial.scale(2.2)).add(tangent.scale(2.8));
            case RECOVERY -> range < 4 ? here.add(tangent.scale(2.3)).subtract(radial)
                    : here.add(radial.scale(Math.min(4, range - 3))).add(tangent.scale(1.4));
            default -> target;
        };
    }

    private Vec3 search(Vec3 here, AbyssalProfile p, long now) {
        if (now >= nextSearch || search == null || here.distanceToSqr(search) < 2) {
            nextSearch = now + 46;
            double angle = boss.getRandom().nextDouble() * Math.TAU;
            Vec3 center = p == null || p.last == null ? here : p.last;
            search = center.add(Math.cos(angle) * 5, 0, Math.sin(angle) * 5);
        }
        return search;
    }

    static double pace(State state) {
        return switch (state) {
            case SEARCH -> .62;
            case INVESTIGATE, UNSTUCK -> .82;
            case RECOVERY -> .64;
            case REPOSITION, ANTI_CHEESE -> .9;
            default -> 1;
        };
    }

    private void steer(Path path, double pace, int phase) {
        Vec3 step = path.getNextEntityPos(boss).subtract(boss.position());
        float yaw = step.horizontalDistanceSqr() < .04 ? boss.getYRot()
                : (float)(Math.atan2(step.z, step.x) * 180 / Math.PI - 90);
        float turn = 13 + 3 * phase;
        float error = Math.abs(Mth.wrapDegrees(yaw - boss.yRotO));
        // Slow before changing direction. Navigation still owns acceleration and collisions.
        if (error > 65) pace *= error > 115 ? .15 : .47;
        speed += Math.clamp(pace - speed, -.38, .2);
        boss.getNavigation().setSpeedModifier(speed);
        boss.setYRot(Mth.approachDegrees(boss.yRotO, yaw, turn));
        boss.yBodyRot = Mth.approachDegrees(boss.yBodyRotO, boss.getYRot(), turn);
        boss.yHeadRot = Mth.approachDegrees(boss.yHeadRotO, boss.yHeadRot, turn + 5);
    }

    void navigate(AbyssalProfile p, Vec3 lure, int phase, long now) {
        navigate(p, lure, phase, now, false, false);
    }

    void navigate(AbyssalProfile p, Vec3 lure, int phase, long now, boolean recovery, boolean surrounded) {
        var tuning = AbyssalTiming.phase(phase);
        var nav = boss.getNavigation();
        Vec3 here = boss.position();
        var path = nav.getPath();
        if (goal != null && anchor != null && now - progressAt >= tuning.stuckTicks()) {
            boolean same = path != null && path == watched;
            if (stalled(now - progressAt, here.distanceToSqr(anchor), here.distanceToSqr(goal),
                    tuning.stuckTicks(), same, same ? path.getNextNodeIndex() - node : 0)) {
                failed(p);
                retry = now;
            } else {
                failures = 0;
                progressAt = now;
                anchor = here;
                watched = path;
                node = path == null ? 0 : path.getNextNodeIndex();
            }
        }
        if (!nav.isDone() && path != null) {
            if (now >= checkStep) {
                checkStep = now + 3;
                if (!AbyssalTerrain.walkable(boss, path)) failed(p);
            }
            if (!nav.isDone()) steer(path, tuning.navigationSpeed() * pace(state), phase);
        }
        if (now < retry) return;
        retry = now + tuning.navigationTicks();
        if (goal != null && (nav.isStuck() || nav.isDone() && here.distanceToSqr(goal) > 4)) failed(p);
        if (state == State.UNSTUCK && goal != null && here.distanceToSqr(goal) <= 4) failures = 0;
        State previous = state;
        state = strategy(p, here, now, lure != null, recovery, surrounded, failures);
        Vec3 target = lure != null ? lure : p != null && p.last != null ? p.last : here;
        Vec3 predicted = target;
        if (state == State.INTERCEPT) {
            double flight = Math.clamp(here.distanceTo(target) / (.32 * tuning.navigationSpeed()), 4, 18);
            Vec3 guess = p.forecast(flight, phase, now, WRConfig.prediction.get());
            if (AbyssalTerrain.clear(boss, target.add(0, .6, 0), guess.add(0, .6, 0))) predicted = guess;
        }
        Vec3 desired = state == State.SEARCH ? search(here, p, now)
                : objective(state, here, target, predicted, side, failures);
        if (state == State.SEARCH) target = desired;
        boss.getLookControl().setLookAt(target.x, target.y + 1, target.z, 19, 16);
        if (here.distanceToSqr(desired) < 1.8) {
            nav.stop();
            goal = intended = anchor = null;
            watched = null;
            speed = 0;
            return;
        }
        if (goal != null && intended != null && previous == state && !nav.isDone()
                && (state == State.UNSTUCK || desired.distanceToSqr(intended) < 3.24)) return;
        int radius = 20;
        while (radius >= 4 && !AbyssalTerrain.routeLoaded(boss, radius)) radius -= 4;
        if (radius < 4) { failed(p); return; }
        Vec3 floor = approach(here, desired, radius, p);
        if (floor == null) { failed(p); return; }
        var route = nav.createPath(BlockPos.containing(floor), 0, radius);
        if (route == null || route.isDone() || !route.canReach() && route.getNodeCount() < 3
                || !AbyssalTerrain.walkable(boss, route)
                || !nav.moveTo(route, Math.min(speed + .2, tuning.navigationSpeed() * pace(state)))) {
            failed(p);
            return;
        }
        goal = floor;
        intended = desired;
        if (anchor == null || previous != state) {
            progressAt = now;
            anchor = here;
            watched = route;
            node = route.getNextNodeIndex();
        }
        if (!route.canReach() && p != null) p.failures = Math.min(10, p.failures + .5);
    }

    private Vec3 approach(Vec3 here, Vec3 desired, int radius, AbyssalProfile p) {
        Vec3 forward = limit(desired.subtract(here), radius - 1);
        Vec3 tangent = new Vec3(-forward.z, 0, forward.x).normalize().scale(side);
        Vec3 step = limit(forward.multiply(1, 0, 1), 5);
        Vec3 best = null;
        double score = Double.NEGATIVE_INFINITY;
        boolean seekCover = p != null && state == State.FLANK && p.ranged > p.melee + .6;
        for (int i = 0; i < 4; i++) {
            Vec3 next = switch (i) {
                case 0 -> here.add(forward);
                case 1 -> here.add(step).add(tangent.scale(2.3));
                case 2 -> here.add(step).subtract(tangent.scale(2.3));
                default -> here.add(step);
            };
            Vec3 floor = AbyssalTerrain.floor(boss.level(), next, 2, 3);
            if (floor == null || !AbyssalTerrain.fits(boss, floor) || here.distanceToSqr(floor) > radius * radius) continue;
            if (!seekCover) return floor;
            double value = Math.min(6, here.distanceTo(p.last) - floor.distanceTo(p.last));
            if (!AbyssalTerrain.clear(boss, floor.add(0, 1.5, 0), p.last.add(0, 1.5, 0))) value += 4;
            if (value > score) { best = floor; score = value; }
        }
        return best;
    }
}
