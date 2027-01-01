package com.bich.shenron.world.altar;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class AltarReconstruction {
    public static final int DELAY = 100;
    private static final int RETRIES_PER_TICK = 8;
    private static final int EFFECTS_PER_TICK = 24;
    private static final int MAX_PISTON_REACH = 13;
    private static final int[] EFFECT_AGES = {20, 40, 60, 70, 80, 90};
    private static final ThreadLocal<BlockPos> RESTORING = new ThreadLocal<>();

    private AltarReconstruction() { }

    private record Original(BlockState state, boolean essential) { }

    public static boolean inArena(ServerLevel level, BlockPos pos) {
        return inArena(level, pos, 0);
    }

    private static boolean inArena(ServerLevel level, BlockPos pos, int margin) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return false;
        int version = ShatteredAltarData.get(level).layoutVersion();
        var colosseum = VoidColosseum.forLayout(version);
        if (colosseum != null) {
            var bounds = colosseum.bounds();
            return pos.getX() >= bounds.minX - margin && pos.getX() < bounds.maxX + margin
                    && pos.getZ() >= bounds.minZ - margin && pos.getZ() < bounds.maxZ + margin
                    && pos.getY() >= bounds.minY - margin && pos.getY() < bounds.maxY + margin;
        }
        if (version != ShatteredAltar.VERSION) return false;
        int radius = ShatteredAltar.RADIUS + margin;
        return pos.getX() >= -radius && pos.getX() <= radius
                && pos.getZ() >= -radius && pos.getZ() <= radius
                && pos.getY() >= ShatteredAltar.MIN_Y - margin && pos.getY() < ShatteredAltar.MAX_Y + margin;
    }

    private static Original original(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return null;
        int version = ShatteredAltarData.get(level).version(pos.getX() >> 4, pos.getZ() >> 4);
        var colosseum = VoidColosseum.forLayout(version);
        if (colosseum != null) {
            var state = colosseum.originalAt(pos);
            if (state.isAir()) return null;
            boolean essential = VoidColosseum.core(pos) || (pos.getY() == -1 && VoidColosseum.core(pos.above()))
                    || pos.equals(VoidColosseum.ARRIVAL.below()) || state.is(Blocks.BEDROCK);
            return new Original(state, essential);
        }
        if (version != ShatteredAltar.VERSION) return null;
        var voxel = ShatteredAltar.blueprint().originalAt(pos.getX(), pos.getY(), pos.getZ());
        return voxel.empty() ? null : new Original(legacyState(voxel.material()), voxel.zone() != AltarGeometry.Zone.DESTRUCTIBLE);
    }

    public static boolean protectedFromBreak(ServerLevel level, BlockPos pos, BlockState state) {
        var original = original(level, pos);
        if (original == null) return false;
        var data = AltarRepairData.get(level);
        return original.essential || data.contains(pos)
                || (state.is(original.state.getBlock()) && !data.canReserve(level.getGameTime() + DELAY));
    }

    public static boolean isAuthoredBlock(ServerLevel level, BlockPos pos, BlockState state) {
        var original = original(level, pos);
        return original != null && state.is(original.state.getBlock());
    }

    public static boolean isBlueprintPosition(ServerLevel level, BlockPos pos) {
        return original(level, pos) != null;
    }

    public static boolean hasBlueprintInChunk(ServerLevel level, int chunkX, int chunkZ) {
        return level.dimension().equals(UnknownRealm.KEY) && ShatteredAltarData.get(level).version(chunkX, chunkZ) != 0;
    }

    public static boolean mayContainBlueprintInSection(ServerLevel level, int chunkX, int chunkZ, int bottomY) {
        int version = ShatteredAltarData.get(level).version(chunkX, chunkZ);
        var colosseum = VoidColosseum.forLayout(version);
        if (colosseum != null)
            return bottomY < colosseum.bounds().maxY && bottomY + 16 > colosseum.bounds().minY;
        return version == ShatteredAltar.VERSION && bottomY < ShatteredAltar.MAX_Y
                && bottomY + 16 > ShatteredAltar.MIN_Y;
    }

    public static boolean isRepairPending(ServerLevel level, BlockPos pos) {
        return inArena(level, pos) && AltarRepairData.get(level).contains(pos);
    }

    /** Intercept the common world mutation so changes without a player or explosion event are also tracked. */
    public static boolean changeBlock(ServerLevel level, BlockPos pos, BlockState replacement, BooleanSupplier write) {
        if (!level.dimension().equals(UnknownRealm.KEY) || !level.getServer().isSameThread()
                || pos.equals(RESTORING.get())) return write.getAsBoolean();
        var original = original(level, pos);
        if (original == null) return write.getAsBoolean();
        var current = level.getBlockState(pos);
        if (current == replacement) return write.getAsBoolean();
        var data = AltarRepairData.get(level);
        if (original.essential || data.contains(pos)) return false;
        if (!current.is(original.state.getBlock()) || replacement.is(current.getBlock())) return write.getAsBoolean();

        // Administrative replacements remain edits. A real removal reserves the resulting hole until repair.
        if (!replacement.isAir() && replacement != current.getFluidState().createLegacyBlock()) return write.getAsBoolean();
        long deadline = level.getGameTime() + DELAY;
        if (!data.canReserve(deadline)) return false;
        var stablePos = pos.immutable();
        var entity = current.hasBlockEntity() ? level.getBlockEntity(stablePos) : null;
        var snapshot = entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
        var repair = new AltarRepairData.Repair(stablePos, original.state, snapshot, deadline);
        data.reserve(repair);
        boolean removed = false;
        try {
            // Container removal hooks otherwise eject an inventory that the snapshot would recreate.
            if (entity != null) level.removeBlockEntity(stablePos);
            removed = write.getAsBoolean();
            return removed;
        } finally {
            if (removed) data.schedule(repair);
            else {
                data.finish(repair);
                if (entity != null && level.getBlockState(stablePos).is(current.getBlock())) {
                    entity.clearRemoved();
                    level.setBlockEntity(entity);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void suppressDrops(BlockDropsEvent event) {
        if (isAuthoredBlock(event.getLevel(), event.getPos(), event.getState())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void preventPistonMoves(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !inArena(level, event.getPos(), MAX_PISTON_REACH)) return;
        if (locked(level, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var resolver = event.getStructureHelper();
        if (resolver == null || !resolver.resolve()) return;
        var direction = resolver.getPushDirection();
        if (resolver.getToPush().stream().anyMatch(pos -> locked(level, pos) || locked(level, pos.relative(direction)))
                || resolver.getToDestroy().stream().anyMatch(pos -> locked(level, pos))) event.setCanceled(true);
    }

    private static boolean locked(ServerLevel level, BlockPos pos) {
        var original = original(level, pos);
        return original != null && (original.essential || isRepairPending(level, pos)
                || level.getBlockState(pos).is(original.state.getBlock()));
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(UnknownRealm.KEY)) return;
        var data = AltarRepairData.get(level);
        long now = level.getGameTime();
        for (int i = 0; i < AltarRepairData.MAX_PER_DEADLINE && due(data.deadlines.peek(), now); i++) {
            resolve(level, data, data.deadlines.remove().repair(), now);
        }
        for (int i = 0; i < RETRIES_PER_TICK && due(data.retries.peek(), now); i++) {
            resolve(level, data, data.retries.remove().repair(), now);
        }
        int particles = EFFECTS_PER_TICK;
        // Effects are sparse milestones with a separate budget and can be skipped under load.
        while (due(data.effects.peek(), now)) {
            var repair = data.effects.remove().repair();
            if (!data.isPending(repair) || now >= repair.deadline()) continue;
            long age = now - (repair.deadline() - DELAY);
            if (particles > 0 && loaded(level, repair.pos())) {
                effect(level, repair, age);
                particles--;
            }
            for (int nextAge : EFFECT_AGES) {
                if (nextAge > age) {
                    data.effects.add(new AltarRepairData.Work(repair, repair.deadline() - DELAY + nextAge));
                    break;
                }
            }
        }
    }

    private static boolean due(AltarRepairData.Work work, long now) { return work != null && work.tick() <= now; }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private static void resolve(ServerLevel level, AltarRepairData data, AltarRepairData.Repair repair, long now) {
        if (loaded(level, repair.pos()) && restore(level, repair)) data.finish(repair);
        else data.retries.add(new AltarRepairData.Work(repair, now + 10));
    }

    private static boolean restore(ServerLevel level, AltarRepairData.Repair repair) {
        var pos = repair.pos();
        var state = repair.state();
        var current = level.getBlockState(pos);
        if (current == state) return true;
        // A chunk may have been edited externally while the server was offline.
        if (!current.isAir() && current != current.getFluidState().createLegacyBlock()) return true;
        if (!clearOccupants(level, pos, state)) return false;
        RESTORING.set(pos);
        try {
            if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return false;
            var entity = repair.blockEntity() == null ? null : level.getBlockEntity(pos);
            if (entity != null) {
                entity.loadWithComponents(repair.blockEntity(), level.registryAccess());
                entity.setChanged();
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            return true;
        } finally {
            RESTORING.remove();
        }
    }

    private static boolean clearOccupants(ServerLevel level, BlockPos pos, BlockState state) {
        var local = state.getCollisionShape(level, pos).toAabbs();
        if (local.isEmpty()) return true;
        var collisions = local.stream().map(box -> box.move(pos)).toList();
        double top = collisions.stream().mapToDouble(box -> box.maxY).max().orElseThrow();
        var area = collisions.stream().reduce(AABB::minmax).orElseThrow();
        var occupants = new LinkedHashSet<>(level.getEntities((Entity) null, area, candidate -> !candidate.isSpectator()
                && touches(collisions, candidate.getBoundingBox())));
        for (var player : level.players()) {
            if (!player.isRemoved() && !player.isSpectator() && touches(collisions, player.getBoundingBox())) occupants.add(player);
        }
        for (Entity entity : occupants) {
            if (entity.isPassenger() || entity.isVehicle()) return false;
            var target = entity.getBoundingBox().move(0, top + .001 - entity.getY(), 0);
            if (safe(level, entity, target, collisions) && touches(collisions, target.move(0, -.05, 0))) {
                entity.teleportTo(entity.getX(), top + .001, entity.getZ());
            } else if (!moveToNearbyFloor(level, entity, pos, collisions)) return false;
            if (touches(collisions, entity.getBoundingBox())) return false;
        }
        return true;
    }

    private static boolean moveToNearbyFloor(ServerLevel level, Entity entity, BlockPos pos, List<AABB> incoming) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var adjacent = pos.relative(direction);
            for (int dy = 0; dy <= 1; dy++) {
                var feet = adjacent.above(dy);
                double x = feet.getX() + .5, y = feet.getY(), z = feet.getZ() + .5;
                var target = entity.getBoundingBox().move(x - entity.getX(), y - entity.getY(), z - entity.getZ());
                if (!safe(level, entity, target, incoming) || level.noBlockCollision(entity, target.move(0, -.05, 0))) continue;
                entity.teleportTo(x, y, z);
                return true;
            }
        }
        return false;
    }

    private static boolean touches(List<AABB> collisions, AABB box) {
        return collisions.stream().anyMatch(box::intersects);
    }

    private static boolean safe(ServerLevel level, Entity entity, AABB box, List<AABB> incoming) {
        var min = BlockPos.containing(box.minX, box.minY, box.minZ);
        var max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return box.maxY <= level.getMaxBuildHeight() && level.getWorldBorder().isWithinBounds(box)
                && ChunkAvailability.hasChunks(level, min, max) && !touches(incoming, box) && level.noCollision(entity, box);
    }

    private static void effect(ServerLevel level, AltarRepairData.Repair repair, long age) {
        var pos = repair.pos();
        double x = pos.getX() + .5, y = pos.getY() + .5, z = pos.getZ() + .5;
        if (age < 60) level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y, z, 5, .42, .42, .42, .035);
        else if (age < 80) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, repair.state()), x, y, z, 4, .28, .28, .28, .01);
        else level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 3, .17, .17, .17, .02);
    }

    private static BlockState legacyState(AltarGeometry.Material material) {
        return switch (material) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
            case BLACKSTONE -> Blocks.BLACKSTONE.defaultBlockState();
            case BLACKSTONE_BRICKS -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case CRACKED_BLACKSTONE -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case BASALT -> Blocks.BASALT.defaultBlockState();
            case POLISHED_BASALT -> Blocks.POLISHED_BASALT.defaultBlockState();
            case STONE_BRICKS -> Blocks.STONE_BRICKS.defaultBlockState();
            case CRACKED_STONE -> Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
            case COBBLESTONE -> Blocks.COBBLESTONE.defaultBlockState();
            case ANDESITE -> Blocks.ANDESITE.defaultBlockState();
            case CHISELED_STONE -> Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
            case STAIRS_NORTH -> stairs(Blocks.STONE_BRICK_STAIRS, Direction.NORTH);
            case STAIRS_SOUTH -> stairs(Blocks.STONE_BRICK_STAIRS, Direction.SOUTH);
            case STAIRS_EAST -> stairs(Blocks.STONE_BRICK_STAIRS, Direction.EAST);
            case STAIRS_WEST -> stairs(Blocks.STONE_BRICK_STAIRS, Direction.WEST);
            case DARK_STAIRS_NORTH -> stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Direction.NORTH);
            case DARK_STAIRS_SOUTH -> stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Direction.SOUTH);
            case DARK_STAIRS_EAST -> stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Direction.EAST);
            case DARK_STAIRS_WEST -> stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Direction.WEST);
        };
    }

    private static BlockState stairs(Block block, Direction facing) {
        return block.defaultBlockState().setValue(StairBlock.FACING, facing);
    }
}
