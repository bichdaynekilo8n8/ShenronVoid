package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Queries must stay in the resident world, including the whole volume swept by the boss. */
public final class AbyssalTerrain {
    private AbyssalTerrain() {}

    public static boolean loaded(Level world, AABB box) {
        return box.minY >= world.getMinBuildHeight() && box.maxY <= world.getMaxBuildHeight()
                && world.getWorldBorder().isWithinBounds(BlockPos.containing(box.minX, box.minY, box.minZ))
                && world.getWorldBorder().isWithinBounds(BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && ChunkAvailability.hasChunks(world, BlockPos.containing(box.minX, box.minY, box.minZ),
                                     BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    public static boolean clear(Entity actor, Vec3 a, Vec3 b) {
        return loaded(actor.level(), new AABB(a, b).inflate(.001))
                && actor.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, actor)).getType() == HitResult.Type.MISS;
    }

    // SonicWave consumes at most three obstructed 1.1-block flight steps.
    public static boolean sonic(Entity actor, Vec3 chest, Vec3 aim) {
        var dir = aim.subtract(chest).normalize();
        var from = chest;
        if (!loaded(actor.level(), new AABB(chest, aim).inflate(.01))) return false;
        if (clear(actor, from, aim)) return true;
        int blocked = 0;
        for (int i = 0; i < 24 && aim.subtract(from).dot(dir) > .01; i++) {
            Vec3 end = from.add(dir.scale(Math.min(1.1,aim.subtract(from).dot(dir))));
            if (!clear(actor, from, end) && ++blocked > 3) return false;
            from = end;
        }
        return true;
    }

    /** Traverse the same floor stratum, allowing a single step up or down per sample. */
    public static Vec3 surface(Entity actor, Vec3 from, Vec3 to) {
        if (!loaded(actor.level(), new AABB(from,to).inflate(.5))) return null;
        int steps = Math.max(1, (int)Math.ceil(from.subtract(to).horizontalDistance()));
        Vec3 previous = floor(actor.level(), from, 1, 2);
        if (previous == null) return null;
        for (int i = 1; i <= steps; i++) {
            Vec3 sample = from.lerp(to, i/(double)steps);
            Vec3 next = floor(actor.level(), new Vec3(sample.x, previous.y, sample.z), 1, 1);
            if (next == null || !clear(actor, previous.add(0,1.15,0), next.add(0,1.15,0))) return null;
            previous = next;
        }
        return Math.abs(previous.y - to.y) <= 1 ? previous : null;
    }

    record Enclosure(Vec3 center, int gaps) {
        boolean gap(int slot) { return (gaps & (1 << slot)) != 0; }
        Vec3 point(int slot, double radius) {
            double angle = Math.TAU * slot / 16;
            return center.add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);
        }
    }

    static Enclosure enclosure(Entity boss, Vec3 point) {
        var center = floor(boss.level(), point, 1, 2);
        if (center == null) return null;
        var ring = new Enclosure(center,0);
        int open = 0, first = -1;
        for (int slot = 0; slot < 16; slot += 2) {
            Vec3 out = ring.point(slot, 11);
            if (!walkableExit(boss,center,out)) continue;
            if (first < 0) { first = slot; continue; }
            int separation = Math.abs(slot - first);
            if (separation >= 4 && separation <= 12) {
                for (int i = -1; i <= 1; i++) open |= 1 << Math.floorMod(first+i,16) | 1 << Math.floorMod(slot+i,16);
                return new Enclosure(center,open);
            }
        }
        return null;
    }

    private static boolean walkableExit(Entity boss, Vec3 center, Vec3 end) {
        Vec3 previous = center;
        for (int step = 1; step <= 22; step++) {
            Vec3 sample = center.lerp(end, step/22d);
            Vec3 next = floor(boss.level(),new Vec3(sample.x,previous.y,sample.z),1,1);
            if (next == null) return false;
            var bounds = new AABB(next.add(-.34,0,-.34),next.add(.34,1.9,.34));
            if (!dry(boss,bounds) || !boss.level().noBlockCollision(boss,bounds)) return false;
            previous = next;
        }
        return true;
    }

    public static Vec3 floor(Level world, Vec3 point, int up, int down) {
        var pos = BlockPos.containing(point);
        if (!ChunkAvailability.hasChunk(world, pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        // Prefer the requested stratum. A higher roof is not the floor under a target.
        for (int step = 0; step <= up + down; step++) {
            int i = step <= up ? step : up - step;
            var feet = pos.offset(0, i, 0);
            var base = feet.below();
            if (world.isOutsideBuildHeight(base) || world.isOutsideBuildHeight(feet)) continue;
            var support = world.getBlockState(base);
            if (!support.getFluidState().isEmpty() || !support.isFaceSturdy(world, base, Direction.UP) || support.is(Blocks.MAGMA_BLOCK)
                    || support.is(Blocks.CAMPFIRE) || support.is(Blocks.SOUL_CAMPFIRE)
                    || support.is(Blocks.CACTUS) || support.is(Blocks.POWDER_SNOW)) continue;
            var block = world.getBlockState(feet);
            if (block.getCollisionShape(world, feet).isEmpty() && block.getFluidState().isEmpty()
                    && !block.is(Blocks.FIRE) && !block.is(Blocks.SOUL_FIRE) && !block.is(Blocks.POWDER_SNOW))
                return new Vec3(point.x, feet.getY(), point.z);
        }
        return null;
    }

    public static boolean fits(Entity entity, Vec3 at) {
        AABB box = entity.getBoundingBox().move(at.subtract(entity.position()));
        return dry(entity, box) && entity.level().noCollision(entity, box);
    }

    static boolean dry(Entity owner, AABB box) {
        var domain = DomainBoundary.forEntity(owner);
        return (domain == null || domain.fits(box)) && loaded(owner.level(), box)
                && !owner.level().containsAnyLiquid(box);
    }

    static boolean dangerous(PathType type) {
        return switch (type) {
            case LAVA, WATER, POWDER_SNOW, DAMAGE_OTHER, DAMAGE_FIRE, DAMAGE_CAUTIOUS,
                    BLOCKED, FENCE, DOOR_WOOD_CLOSED, DOOR_IRON_CLOSED -> true;
            default -> false;
        };
    }

    /** Check the moving body, including the vertical leg of a step. Occupied goals can
     * be pursued, but the path must never rely on Warden's vanilla fire/lava malus. */
    public static boolean walkable(Mob mob, Path path) {
        if (path == null || path.isDone()) return false;
        Vec3 prev = mob.position();
        int index = path.getNextNodeIndex();
        int end = Math.min(path.getNodeCount(), index + 3);
        for (int i = index; i < end; i++) {
            Vec3 next = path.getEntityPosAtNode(mob, i);
            if (next.distanceToSqr(prev) < .04) continue;
            if (dangerous(path.getNode(i).type) || next.y > prev.y + 1.25 || next.y < prev.y - 1.5
                    || floor(mob.level(), next, 0, 0) == null) return false;
            double y = Math.max(prev.y, next.y);
            Vec3 from = new Vec3(prev.x, y, prev.z), to = new Vec3(next.x, y, next.z);
            if (!walkSweep(mob, from, to) || prev.y < y && !walkSweep(mob, prev, from)
                    || next.y < y && !walkSweep(mob, to, next)) return false;
            prev = next;
        }
        return true;
    }

    private static boolean walkSweep(Mob mob, Vec3 a, Vec3 b) {
        var box = mob.getBoundingBox().move(a.subtract(mob.position())).expandTowards(b.subtract(a));
        return dry(mob, box) && mob.level().noBlockCollision(mob, box);
    }

    static boolean safeSpawn(Entity child, Entity boss) {
        var box = child.getBoundingBox().inflate(.12, 0, .12);
        var spacing = box.inflate(.35, 0, .35);
        if (!dry(boss, box) || !loaded(child.level(), spacing) || !child.level().noCollision(child, box)
                || floor(child.level(), child.position(), 0, 0) == null
                || !child.level().getEntities(child, spacing, e -> e.isAlive() && !e.isSpectator()).isEmpty()
                || !clear(boss, boss.position().add(0, .7, 0), child.position().add(0, .7, 0))) return false;
        // A clear ray alone would still allow an isolated ledge across a ravine.
        if (child instanceof com.bich.shenron.world.fracture.abyssal.SculkSpawn) {
            int steps = (int)Math.ceil(child.distanceTo(boss) * 2);
            double height = boss.getY();
            for (int i = 1; i < steps; i++) {
                var at = floor(child.level(), boss.position().lerp(child.position(), (double)i / steps), 1, 1);
                if (at == null || Math.abs(at.y - height) > 1 || !fits(child, at)) return false;
                height = at.y;
            }
            if (Math.abs(child.getY() - height) > 1) return false;
        }
        return true;
    }

    static Vec3 arc(Vec3 a, Vec3 b, int step) {
        double k = step / 18.;
        return a.lerp(b, k).add(0, (6 + a.distanceTo(b) * .15) * 4 * k * (1 - k), 0);
    }

    static boolean sweep(Entity boss, Vec3 from, Vec3 to) {
        var box = boss.getBoundingBox().move(from.subtract(boss.position())).expandTowards(to.subtract(from));
        return dry(boss, box) && boss.level().noCollision(boss, box);
    }

    static boolean leap(Entity boss, Vec3 to) {
        Vec3 start = boss.position(), prev = start;
        if (to == null || start.subtract(to).horizontalDistanceSqr() > 324 || Math.abs(start.y - to.y) > 7
                || floor(boss.level(), to, 0, 0) == null || !fits(boss, to)) return false;
        for (int i = 1; i <= 18; i++) {
            Vec3 next = arc(start, to, i);
            if (!sweep(boss, prev, next)) return false;
            prev = next;
        }
        return true;
    }

    static Vec3 destination(Mob boss, Vec3 point, boolean leap) {
        Vec3 dir = point.subtract(boss.position()).multiply(1, 0, 1).normalize();
        for (int i = 0; i < 5; i++) {
            var offset = switch (i) {
                case 0 -> dir.scale(-1.55);
                case 1 -> Vec3.ZERO;
                case 2 -> new Vec3(-dir.z, 0, dir.x).scale(1.7);
                case 3 -> new Vec3(dir.z, 0, -dir.x).scale(1.7);
                default -> dir.scale(-2.7);
            };
            Vec3 at = floor(boss.level(), point.add(offset), 1, 2);
            if (at == null || !fits(boss, at) || !boss.level().getEntities(boss,
                    boss.getBoundingBox().move(at.subtract(boss.position())), e -> e instanceof net.minecraft.world.entity.LivingEntity).isEmpty()) continue;
            if (leap ? leap(boss, at) : burrow(boss, boss.position(), at)) return at;
        }
        return null;
    }

    static boolean burrow(Entity boss, Vec3 from, Vec3 to) {
        if (to == null || from.distanceToSqr(to) > 26 * 26 || floor(boss.level(), to, 0, 0) == null
                || !fits(boss, to)) return false;
        int steps = (int)Math.ceil(from.distanceTo(to) * 1.7);
        Vec3 prev = from;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, (double)i / steps);
            if (!burrowStep(boss, prev, point)) return false;
            prev = point;
        }
        return steps > 0;
    }

    /** The visible moving mound is 1.4 blocks wide and high. A burrow never mines a block. */
    static boolean burrowStep(Entity boss, Vec3 previous, Vec3 next) {
        if (previous == null || next == null || previous.distanceToSqr(next) > 1) return false;
        var sweep = new AABB(previous, next).inflate(.7, 0, .7).expandTowards(0, 1.4, 0);
        return dry(boss, sweep) && boss.level().noBlockCollision(boss, sweep)
                && substrate(boss.level(), next) && substrate(boss.level(), previous.lerp(next, .5));
    }

    static boolean substrate(Level world, Vec3 point) {
        var pos = BlockPos.containing(point);
        if (!ChunkAvailability.hasChunk(world, pos) || !world.getWorldBorder().isWithinBounds(pos)) return false;
        for (int i = 1; i <= 3; i++) {
            var ground = pos.below(i);
            if (world.isOutsideBuildHeight(ground)) return false;
            var state = world.getBlockState(ground);
            if (!state.getFluidState().isEmpty()) return false;
            if (state.isFaceSturdy(world, ground, Direction.UP)) return true;
        }
        return false;
    }

    public static boolean routeLoaded(Mob mob, int range) {
        int r = range + 8;
        return ChunkAvailability.hasChunks(mob.level(), mob.blockPosition().offset(-r, 0, -r), mob.blockPosition().offset(r, 0, r));
    }
}
