package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

import static com.bich.shenron.world.fracture.GuardianCombatConfig.*;

/**
 * Short local probes only. The entity's actual move still resolves vanilla collision shapes.
 */
final class WitherFlight {
    private final WitherBoss boss;
    private final ServerLevel level;
    private Vec3 waypoint, previous, dodge = Vec3.ZERO;
    private int side = 1, blocked, focus;
    private long evadeUntil, nextProbe, nextTurn, nextDodge, detourUntil;
    private boolean flanking;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    WitherFlight(WitherBoss boss) {
        this.boss = boss;
        level = (ServerLevel) boss.level();
    }

    static Vec3 limit(Vec3 v, double cap) {
        double length = v.lengthSqr();
        return length > cap * cap ? v.scale(cap / Math.sqrt(length)) : v;
    }

    static Vec3 steer(Vec3 current, Vec3 desired, double speed, double acceleration, double degrees) {
        double length = current.length();
        if (length > .02 && desired.lengthSqr() > .0004) {
            Vec3 axis = current.scale(1 / length);
            Vec3 dir = desired.normalize();
            double dot = Mth.clamp(axis.dot(dir), -1, 1);
            double angle = Math.toRadians(degrees);
            if (dot < Math.cos(angle)) {
                Vec3 tangent = dir.subtract(axis.scale(dot)).normalize();
                if (dot < -.85) desired = Vec3.ZERO;
                else desired = axis.scale(Math.cos(angle)).add(tangent.scale(Math.sin(angle))).scale(desired.length());
            }
        }
        return limit(current.add(limit(desired.subtract(current), acceleration)), speed);
    }

    boolean loaded(Vec3 a, Vec3 b) {
        return ChunkAvailability.hasChunks(level, BlockPos.containing(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z)),
                BlockPos.containing(Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
    }

    boolean visible(Vec3 a, Vec3 b) {
        return loaded(a, b) && clip(a, b).getType() == HitResult.Type.MISS;
    }

    BlockHitResult clip(Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
    }

    // The broad phase alone would reject diagonal paths that only skirt a corner.
    static boolean sweptHit(AABB body, Vec3 step, AABB block) {
        if (!body.expandTowards(step).intersects(block)) return false;
        if (body.intersects(block) || body.move(step).intersects(block)) return true;
        Vec3 center = body.getCenter();
        return block.inflate(body.getXsize() * .5, body.getYsize() * .5, body.getZsize() * .5)
                .clip(center, center.add(step)).isPresent();
    }

    private boolean clear(AABB body, Vec3 step, DomainInstance domain) {
        if (domain != null && !domain.fits(body.move(step))) return false;
        body = body.deflate(.0001);
        AABB corridor = body.expandTowards(step);
        if (corridor.minY < level.getMinBuildHeight() || corridor.maxY > level.getMaxBuildHeight()) return false;
        var first = BlockPos.containing(corridor.minX, corridor.minY, corridor.minZ);
        var last = BlockPos.containing(corridor.maxX, corridor.maxY, corridor.maxZ);
        if (!ChunkAvailability.hasChunks(level, first, last) || !level.getWorldBorder().isWithinBounds(first)
                || !level.getWorldBorder().isWithinBounds(last)) return false;
        for (var shape : level.getBlockCollisions(boss, corridor)) {
            for (var block : shape.toAabbs()) if (sweptHit(body, step, block)) return false;
        }
        for (var shape : level.getEntityCollisions(boss, corridor)) {
            for (var obstacle : shape.toAabbs()) if (sweptHit(body, step, obstacle)) return false;
        }
        return true;
    }

    boolean free(Vec3 step) {
        if (!Double.isFinite(step.lengthSqr())) return false;
        var domain = DomainBoundary.forEntity(boss);
        // Non-members can encounter another fight's sealed arena in this dimension.
        return (domain != null || DomainBoundary.motion(boss, step).equals(step))
                && clear(boss.getBoundingBox(), step, domain);
    }

    Vec3 chargeAim(Vec3 targetCenter) {
        // Aiming the Wither's centre at a standing player's centre buries its feet in the floor.
        return targetCenter.add(0, Math.max(0, boss.getBbHeight() * .5 - .78), 0);
    }

    boolean chargeClear(Vec3 destination) {
        AABB body = boss.getBoundingBox();
        Vec3 delta = destination.subtract(body.getCenter());
        double distance = delta.length();
        if (!Double.isFinite(distance) || distance < .1 || distance > 42) return false;
        // Fixed-size segments keep a long diagonal charge from enumerating an entire cuboid.
        int count = Mth.ceil(distance / 3);
        Vec3 step = delta.scale(1. / count);
        var domain = DomainBoundary.forEntity(boss);
        if (domain == null && !DomainBoundary.motion(boss, delta).equals(delta)) return false;
        for (int i = 0; i < count; i++) {
            if (!clear(body, step, domain)) return false;
            body = body.move(step);
        }
        return true;
    }

    private void evade(long now, Vec3 lateral) {
        if (now < nextDodge || boss.isPowered()) return;
        nextDodge = now + 6;
        Vec3 center = boss.getBoundingBox().getCenter();
        for (var shot : level.getEntitiesOfClass(Projectile.class, boss.getBoundingBox().inflate(10),
                p -> p.getOwner() != boss && p.getDeltaMovement().lengthSqr() > .12)) {
            Vec3 v = shot.getDeltaMovement(), delta = center.subtract(shot.position());
            double t = delta.dot(v) / v.lengthSqr();
            if (t < 1 || t > 9 || delta.subtract(v.scale(t)).lengthSqr() > 3
                    || boss.getLookAngle().dot(delta.normalize()) > .25 || !visible(center, shot.position())) continue;
            if (free(lateral.scale(2))) dodge = lateral;
            else if (free(lateral.scale(-2))) dodge = lateral.reverse();
            else if (free(UP.scale(2))) dodge = UP;
            else break;
            evadeUntil = now + 7;
            nextDodge = now + 38;
            break;
        }
    }

    static double radial(double distance, int phase, boolean closing) {
        double ideal = phase == 1 ? (closing ? 14 : 17) : phase == 2 ? (closing ? 9 : 12) : (closing ? 7 : 10);
        return Mth.clamp((distance - ideal) / 8, -1, 1);
    }

    WitherTactics.State move(WitherTactics.Contact c, int phase, long now, boolean rising) {
        return move(c, phase, now, rising, rising ? GuardianAttack.BARRAGE : GuardianAttack.SKULLS, false);
    }

    WitherTactics.State move(WitherTactics.Contact c, int phase, long now, boolean rising,
                             GuardianAttack planned, boolean reposition) {
        Vec3 here = boss.getBoundingBox().getCenter();
        if (c == null || c.seen < 0) {
            Vec3 brake = boss.getDeltaMovement().scale(.72);
            boss.setDeltaMovement(brake.lengthSqr() > 1e-6 && free(brake) ? brake : Vec3.ZERO);
            waypoint = previous = null;
            focus = blocked = 0;
            return WitherTactics.State.IDLE;
        }
        var profile = WitherPhaseProfile.of(phase);
        if (focus != c.entity.getId() || now > nextProbe + 5) {
            focus = c.entity.getId();
            blocked = 0;
            waypoint = previous = null;
            nextProbe = nextTurn = evadeUntil = detourUntil = now;
        }
        double distance = c.last.distanceTo(here);
        boolean intercept = c.visible && (c.elytra || c.fleeing);
        Vec3 delta = (intercept ? c.predict(Math.min(14, distance / profile.speed())) : c.last).subtract(here);
        Vec3 forward = new Vec3(delta.x, 0, delta.z).normalize();
        if (forward.lengthSqr() < .01) forward = Vec3.directionFromRotation(0, boss.yBodyRot);
        Vec3 lateral = forward.cross(UP);
        if (now >= nextTurn) {
            side = Math.abs(c.dodge) > .38 ? (c.dodge > 0 ? -1 : 1) : -side;
            nextTurn = now + (phase == 1 ? 68 : phase == 2 ? 49 : 32) + boss.getRandom().nextInt(18);
        }
        boolean retreat = c.visible && (c.melee || distance < (phase == 1 ? 11 : 5));
        boolean chase = !retreat && (distance > PURSUIT.get() || intercept && distance > 14
                || distance > range(GuardianAttack.SKULLS) && distance > 20);
        boolean press = c.healing || c.stationary > 20 || phase == 3 && (now / 70 & 1) == 0;
        boolean flank = !c.visible || c.shield > 8 || reposition;
        if (flank != flanking) {
            flanking = flank;
            nextProbe = now;
        }
        double radial = radial(delta.horizontalDistance(), phase, press);
        if (planned == GuardianAttack.LASER || planned == GuardianAttack.BARRAGE)
            radial = Mth.clamp((distance - 19) / 9, -1, 1);
        else if (planned == GuardianAttack.CHARGE) radial = Mth.clamp((distance - 12) / 7, -1, 1);
        if (chase) radial = 1;
        if (retreat) radial = -1;
        double orbit = flank ? 1 : chase ? .13 : retreat ? .55 : c.ranged ? .94 : phase == 2 ? .5 : .74;
        double height = rising ? 11 : retreat ? 5 : phase == 1 ? 4 : phase == 2 ? 2.2 : 3.2;
        double y = Mth.clamp((delta.y + height + (intercept ? 0 : c.velocity.y * 3)) * .18, -1, 1);
        if (Math.abs(delta.y) > 9 && !retreat) radial *= .38;
        Vec3 desired = forward.scale(radial).add(lateral.scale(side * orbit)).add(0, y, 0)
                .add(limit(c.velocity, .6).scale(intercept ? .2 : chase ? .8 : .28));
        if (rising) desired = desired.multiply(.32, 1, .32);
        else evade(now, lateral.scale(side));
        double cap = profile.speed() * DomainCombat.flightSpeed(boss);
        int interval = 6 - phase;
        if (waypoint != null && waypoint.distanceToSqr(here) < .49) nextProbe = now;
        if (now >= nextProbe) {
            nextProbe = now + interval;
            if (previous != null && previous.distanceToSqr(here) < .09) blocked = Math.min(12, blocked + 1);
            else blocked = 0;
            previous = here;
            if (blocked == 2 || blocked == 6) {
                side = -side;
                detourUntil = now + 12;
            }
            double probe = Mth.clamp(cap * interval + 1, 2.5, 5);
            boolean detour = now < detourUntil || blocked >= 2;
            waypoint = flank || detour || !free(desired.normalize().scale(probe))
                    ? waypoint(here, desired, forward, lateral.scale(side), c.last, probe, flank, detour) : null;
        }
        if (waypoint != null) desired = waypoint.subtract(here);
        if (now < evadeUntil && !rising) desired = dodge;
        double speed = cap * (chase || retreat || now < evadeUntil ? 1 : phase == 1 ? .7 : phase == 2 ? .85 : .94);
        Vec3 step = steer(boss.getDeltaMovement(), limit(desired, 1).scale(speed), cap,
                profile.acceleration(), profile.bodyTurn());
        if (!free(step)) {
            nextProbe = Math.min(nextProbe, now + 2);
            step = slide(step);
        }
        boss.setDeltaMovement(step);
        return waypoint != null || flank || retreat || now < evadeUntil ? WitherTactics.State.REPOSITION
                : chase ? WitherTactics.State.CHASE : WitherTactics.State.ORBIT;
    }

    private Vec3 waypoint(Vec3 here, Vec3 desire, Vec3 forward, Vec3 tangent, Vec3 target, double probe,
                          boolean flank, boolean detour) {
        Vec3 best = null;
        double score = Double.NEGATIVE_INFINITY;
        // Reverse along the wall first, then change altitude. Only a trapped boss probes small escape gaps.
        for (int i = 0; i < (blocked >= 6 ? 16 : 10); i++) {
            Vec3 dir = switch (i) {
                case 0 -> desire.normalize();
                case 1, 2 -> i == 1 ? tangent : tangent.reverse();
                case 3, 4 -> i == 3 ? UP : UP.reverse();
                case 5, 6 -> i == 5 ? forward : forward.reverse();
                case 7, 8 -> forward.add(tangent.scale(i == 7 ? 1 : -1)).normalize();
                case 9 -> desire.multiply(1, 0, 1).normalize();
                case 10, 11 -> tangent.add(0, i == 10 ? 1 : -1, 0).normalize();
                case 12, 13 -> tangent.reverse().add(0, i == 12 ? 1 : -1, 0).normalize();
                default -> forward.reverse().add(tangent.scale(i == 14 ? 1 : -1)).normalize();
            };
            if (dir.lengthSqr() < .01) continue;
            Vec3 step = dir.scale(probe);
            double rank = desire.dot(dir) + (i == 1 ? .25 : 0);
            if (!free(step)) {
                if (blocked < 4) continue;
                step = dir.scale(.85);
                if (!free(step)) continue;
                rank -= 1;
            }
            if (detour) rank += blocked >= 6 ? -3 * forward.dot(dir)
                    : blocked >= 4 ? 3 * Math.abs(dir.y) : 2 * tangent.dot(dir);
            if (flank && visible(boss.getEyePosition().add(step), target)) rank += 2;
            if (rank > score) {
                best = here.add(step);
                score = rank;
            }
        }
        return best;
    }

    // Keep tangential velocity when a wall, low ceiling or sloped domain roof clips the normal.
    private Vec3 slide(Vec3 step) {
        Vec3 best = Vec3.ZERO;
        for (int axis = 0; axis < 3; axis++) {
            Vec3 candidate = step.multiply(axis == 0 ? 0 : 1, axis == 1 ? 0 : 1, axis == 2 ? 0 : 1);
            if (candidate.lengthSqr() > best.lengthSqr() && !candidate.equals(step) && free(candidate)) best = candidate;
        }
        if (best != Vec3.ZERO) return best;
        // At the intersection of two walls the only legal escape can be a single axis.
        for (int axis = 0; axis < 3; axis++) {
            Vec3 candidate = step.multiply(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            if (candidate.lengthSqr() > best.lengthSqr() && !candidate.equals(step) && free(candidate)) best = candidate;
        }
        return best;
    }

    int stuck() {
        return blocked;
    }
}
