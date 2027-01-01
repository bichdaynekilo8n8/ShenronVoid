package com.bich.shenron.entity;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import static com.bich.shenron.combat.ShenronRestorationRules.*;

/** Bounded ground search at cast start only. Never loads or generates a remote chunk. */
final class ShenronRestorationSite {
    private ShenronRestorationSite() {}

    static Vec3[] find(ServerLevel level, ShenronBossEntity boss) {
        BlockPos center = boss.blockPosition();
        var focus = boss.getTarget();
        BlockPos seed = focus != null && focus.isAlive() && boss.distanceToSqr(focus) <= 24 * 24
                ? focus.blockPosition() : center;
        BlockPos start = ground(level, seed);
        if (start == null) return null;
        // A real two-block-tall approach from the arena floor, including single-block steps.
        Map<Long, BlockPos> reachable = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        reachable.put(column(start), start);
        while (!queue.isEmpty()) {
            BlockPos at = queue.removeFirst();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos p = at.relative(dir);
                if (Math.abs(p.getX() - center.getX()) > 24 || Math.abs(p.getZ() - center.getZ()) > 24
                        || reachable.containsKey(column(p)) || !ChunkAvailability.hasChunk(level, p)
                        || !level.getWorldBorder().isWithinBounds(p)) continue;
                if (!walkable(level, p)) {
                    if (walkable(level, p.above()) && clear(level, at.above(2))) p = p.above();
                    else if (walkable(level, p.below()) && clear(level, p.above())) p = p.below();
                    else continue;
                }
                reachable.put(column(p), p);
                queue.addLast(p);
            }
        }
        Vec3[] chosen = new Vec3[SWORDS];
        for (int q = 0; q < SWORDS; q++) {
            double offset = boss.getRandom().nextDouble();
            for (int k = 0; k < 36; k++) {
                double a = angle(q, (offset + k * .61803398875D) % 1);
                double x = boss.getX() + RADIUS * Math.cos(a);
                double z = boss.getZ() + RADIUS * Math.sin(a);
                BlockPos feet = reachable.get(column(BlockPos.containing(x, 0, z)));
                if (feet == null) continue;
                Vec3 point = new Vec3(x, feet.getY(), z);
                if (safe(level, boss, point)) { chosen[q] = point; break; }
            }
            if (chosen[q] == null) return null; // all four or none
        }
        return chosen;
    }

    private static long column(BlockPos p) { return BlockPos.asLong(p.getX(), 0, p.getZ()); }

    private static BlockPos ground(ServerLevel level, BlockPos seed) {
        if (!ChunkAvailability.hasChunk(level, seed)) return null;
        for (int below = 0; below <= 48; below++) {
            BlockPos p = seed.below(below);
            if (walkable(level, p)) return p;
            if (!clear(level, p)) return null;
        }
        return null;
    }

    private static boolean clear(ServerLevel level, BlockPos p) {
        var state = level.getBlockState(p);
        return state.isAir() || (!state.is(net.minecraft.tags.BlockTags.FIRE)
                && !state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                && state.getFluidState().isEmpty() && state.getCollisionShape(level, p).isEmpty());
    }

    private static boolean walkable(ServerLevel level, BlockPos p) {
        var floor = p.below();
        if (floor.getY() < level.getMinBuildHeight() || p.getY() + 1 >= level.getMaxBuildHeight()) return false;
        var state = level.getBlockState(floor);
        return !state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                && state.isFaceSturdy(level, floor, Direction.UP) && state.getFluidState().isEmpty()
                && clear(level, p) && clear(level, p.above());
    }

    static boolean safe(ServerLevel level, ShenronBossEntity boss, Vec3 point) {
        BlockPos feet = BlockPos.containing(point);
        if (!level.isPositionEntityTicking(feet) || !ChunkAvailability.hasChunks(level, feet.offset(-2, 0, -2), feet.offset(2, 7, 2))
                || point.y + ShenronRestorationSwordEntity.HEIGHT > level.getMaxBuildHeight()
                || !walkable(level, feet)) return false;
        AABB area = new AABB(point.x - .86, point.y, point.z - .86,
                point.x + .86, point.y + ShenronRestorationSwordEntity.HEIGHT, point.z + .86);
        if (!level.getWorldBorder().isWithinBounds(area)) return false;
        for (BlockPos block : BlockPos.betweenClosed(BlockPos.containing(area.minX, area.minY, area.minZ),
                BlockPos.containing(area.maxX, area.maxY, area.maxZ))) {
            if (!clear(level, block)) return false;
        }
        return level.noCollision(area)
                && !level.containsAnyLiquid(area)
                && com.bich.shenron.world.altar.AltarEncounter.fits(boss, level, area);
    }
}
