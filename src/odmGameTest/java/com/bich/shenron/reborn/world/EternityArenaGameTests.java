package com.bich.shenron.reborn.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class EternityArenaGameTests {
    @GameTest(template = "empty", batch = "eternity_arena", timeoutTicks = 1800)
    public static void arenaBuildCrystalReloadAndRollback(GameTestHelper test) {
        var end = test.getLevel().getServer().getLevel(Level.END);
        test.assertTrue(end != null, "End is available");
        var owner = UUID.randomUUID();
        var encounter = UUID.randomUUID();
        var testOrigin = test.absolutePos(BlockPos.ZERO);
        var podium = new BlockPos(1024 + Math.floorMod(testOrigin.getX(), 64) * 160, 132,
                -1024 - Math.floorMod(testOrigin.getZ(), 64) * 160);
        var vanilla = SpikeFeature.getSpikesForLevel(end);
        var standard = EternityArenaLayout.create(encounter, owner, podium, 256, 600, 112, 256, vanilla);
        test.assertTrue(standard.towers().size() == 10 && standard.radius() == 112 && standard.towerRadius() == 72, "Ten offset towers on the default ring");
        for (int i = 0; i < 10; i++) {
            var a = standard.towers().get(i);
            var b = standard.towers().get((i + 1) % 10);
            double separation = Math.hypot(a.crystal().getX() - b.crystal().getX(), a.crystal().getZ() - b.crystal().getZ());
            test.assertTrue(separation > 43 && separation < 46, "Stable 36-degree spacing");
            test.assertTrue(a.spike().getHeight() - a.footing() >= 16 && a.spike().getHeight() - a.footing() <= 28, "Compact tower height");
            test.assertTrue(a.envelope().maxY > a.spike().getHeight() && a.envelope().getXsize() > 2 * a.spike().getRadius(),
                    "Footprint accounts for the crown and shards");
        }
        test.assertTrue(EternityArenaLayout.load(standard.save()).towers().getFirst().crystal()
                .equals(standard.towers().getFirst().crystal()), "Layout survives NBT");
        var legacy = standard.save();
        legacy.remove("ContinuousFloor");
        test.assertTrue(!EternityArenaLayout.load(legacy).continuousFloor(),
                "Saves without a floor version retain their original geometry");
        var fixtureChunks = new LinkedHashSet<ChunkPos>();
        var previous = EternityArena.layout(end);
        for (BlockPos center : new BlockPos[]{BlockPos.ZERO, podium, previous == null ? podium : previous.podium()}) {
            var origin = new ChunkPos(center);
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
                fixtureChunks.add(new ChunkPos(origin.x + x, origin.z + z));
        }
        for (var chunk : fixtureChunks) {
            end.setChunkForced(chunk.x, chunk.z, true);
            end.getChunk(chunk.x, chunk.z);
        }
        int[] step = {EternityArena.layout(end) == null ? 0 : -1};
        boolean[] reloaded = {false};
        BlockPos[] edited = new BlockPos[1];
        BlockPos[] stair = new BlockPos[1];
        BlockPos outside = podium.offset(114, 0, 0);
        for (int tick = 1; tick < 1799; tick++) test.runAtTickTime(tick, () -> {
            var arena = EternityArena.get(end);
            if (step[0] == -1) {
                var pending = EternityArena.layout(end);
                if (pending == null || arena.rollback(end, pending.encounter(), false)) step[0] = 0;
            } else if (step[0] == 0) {
                var result = arena.form(end, encounter, owner, podium, 112, 72, 360, false, false);
                test.assertTrue(result != EternityArena.Result.FAILED, "Safe construction required: " + arena.obstruction());
                var protectedCell = podium.offset(38, -1, 0);
                test.assertTrue(!end.setBlockAndUpdate(protectedCell, Blocks.GOLD_BLOCK.defaultBlockState()),
                        "World writes are denied during construction");
                if (!reloaded[0] && arena.progress() > .24 && result == EternityArena.Result.WAITING) {
                    try {
                        var saved = end.getDataStorage().readTagFromDisk(EternityArena.DATA_ID, null,
                                net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
                        end.getDataStorage().set(EternityArena.DATA_ID,
                                EternityArena.load(saved.getCompound("data"), end.registryAccess()));
                        reloaded[0] = true;
                    } catch (java.io.IOException error) {
                        throw new java.io.UncheckedIOException(error);
                    }
                    return;
                }
                if (result != EternityArena.Result.READY) return;
                test.assertTrue(reloaded[0] && arena.alive() == 10, "Reload resumes construction with ten managed crystals");
                for (int x = -112; x <= 112; x++) for (int z = -112; z <= 112; z++) {
                    var floor = podium.offset(x, -1, z);
                    if (standard.contains(floor)) test.assertTrue(!end.isEmptyBlock(floor), "A continuous island covers the arena");
                }
                var first = standard.towers().getFirst();
                stair[0] = EternityArenaLayout.approach(first.spike(), first.footing()).keySet().iterator().next();
                test.assertTrue(end.getBlockState(stair[0]).is(Blocks.END_STONE_BRICKS), "Crystal has a built-in walkable ascent");
                for (var tower : EternityArena.layout(end).towers())
                    test.assertTrue(canWalkToCrystal(end, tower), "A walkable ascent reaches tower " + tower.index());
                test.assertTrue(end.setBlockAndUpdate(outside, Blocks.GOLD_BLOCK.defaultBlockState()),
                        "Writes outside the arena succeed");
                var tower = EternityArena.layout(end).towers().getLast();
                var pos = tower.crystal();
                var crystals = end.getEntitiesOfClass(EndCrystal.class, new AABB(pos).inflate(1), arena::isOwned);
                test.assertTrue(crystals.size() == 1, "One crystal at this exact tower");
                var crystal = crystals.getFirst();
                arena.destroyed(end, crystal);
                crystal.discard();
                test.assertTrue(arena.startRestoration(end).size() == 1 && arena.restore(end, tower.spike()), "Phase 3 restores only its missing slot");
                var after = end.getEntitiesOfClass(EndCrystal.class, new AABB(pos).inflate(1), arena::isOwned);
                test.assertTrue(after.size() == 1, "Phase 3 does not duplicate the crystal");
                arena.destroyed(end, after.getFirst());
                after.getFirst().discard();
                var persisted = EternityArena.load(arena.save(new CompoundTag(), end.registryAccess()), end.registryAccess());
                test.assertTrue(persisted.alive() == 9 && persisted.pending(end).isEmpty(), "Destroyed restoration cannot replay after reload");
                edited[0] = pos.below(5);
                var installed = end.getBlockState(edited[0]);
                test.assertTrue(end.getChunkAt(edited[0]).setBlockState(edited[0], Blocks.GOLD_BLOCK.defaultBlockState(), false) == null
                        && end.getBlockState(edited[0]) == installed, "Direct chunk writes are denied");
                test.assertTrue(!end.destroyBlock(edited[0], true), "Terrain cannot be broken for drops");
                end.explode(null, edited[0].getX() + .5, edited[0].getY() + .5, edited[0].getZ() + .5,
                        3, Level.ExplosionInteraction.TNT);
                test.assertTrue(end.getBlockState(edited[0]) == installed, "Explosions cannot change arena terrain");
                step[0] = 1;
            } else if (step[0] == 1 && arena.rollback(end, encounter, false)) {
                test.assertTrue(EternityArena.layout(end) == null, "No layout or tickets remain after rollback");
                test.assertTrue(end.setBlockAndUpdate(edited[0], Blocks.GOLD_BLOCK.defaultBlockState()), "Rollback releases block protection");
                test.assertTrue(end.getBlockState(podium.offset(38, -1, 0)).isAir(), "Artificial foundation is rolled back");
                test.assertTrue(end.getBlockState(stair[0]).isAir(), "Tower stairs are rolled back with the crown");
                end.removeBlock(outside, false);
                end.removeBlock(edited[0], false);
                for (var chunk : fixtureChunks) end.setChunkForced(chunk.x, chunk.z, false);
                step[0] = 2;
                test.succeed();
            }
        });
        test.runAtTickTime(1799, () -> test.assertTrue(step[0] == 2,
                "Arena transaction timed out in step " + step[0] + " at " + EternityArena.get(end).progress()));
    }

    private static boolean canWalkToCrystal(ServerLevel level, EternityArenaLayout.Tower tower) {
        var top = tower.crystal();
        int radius = tower.spike().getRadius() + 6;
        int floor = tower.footing() + 1;
        var open = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            var feet = new BlockPos(top.getX() + x, floor, top.getZ() + z);
            if (walkable(level, feet)) { open.add(feet); seen.add(feet); }
        }
        while (!open.isEmpty()) {
            var feet = open.removeFirst();
            if (feet.getY() >= top.getY() - 1 && feet.distSqr(top) <= 5) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
                var next = feet.relative(side).offset(0, dy, 0);
                if (next.getY() < floor || next.getY() > top.getY()
                        || Math.abs(next.getX() - top.getX()) > radius || Math.abs(next.getZ() - top.getZ()) > radius) continue;
                if (dy > 0 && !level.isEmptyBlock(feet.above(2))) continue;
                if (walkable(level, next) && seen.add(next)) open.add(next);
            }
        }
        return false;
    }

    private static boolean walkable(ServerLevel level, BlockPos feet) {
        var support = feet.below();
        return level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())
                && level.getBlockState(support).isFaceSturdy(level, support, Direction.UP);
    }
}
