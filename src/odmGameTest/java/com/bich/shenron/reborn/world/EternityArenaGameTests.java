package com.bich.shenron.reborn.world;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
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
        test.assertTrue(standard.towers().size() == 10 && standard.towerRadius() == 112, "Ten offset towers on the default ring");
        for (int i = 0; i < 10; i++) {
            var a = standard.towers().get(i);
            var b = standard.towers().get((i + 1) % 10);
            double separation = Math.hypot(a.crystal().getX() - b.crystal().getX(), a.crystal().getZ() - b.crystal().getZ());
            test.assertTrue(separation > 67 && separation < 71, "Stable 36-degree spacing");
            test.assertTrue(a.envelope().maxY > a.spike().getHeight() && a.envelope().getXsize() > 2 * a.spike().getRadius(),
                    "Footprint accounts for the crown and shards");
        }
        test.assertTrue(EternityArenaLayout.load(standard.save()).towers().getFirst().crystal()
                .equals(standard.towers().getFirst().crystal()), "Layout survives NBT");
        var arena = EternityArena.get(end);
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
        BlockPos[] edited = new BlockPos[1];
        BlockPos[] cage = new BlockPos[1];
        for (int tick = 1; tick < 1799; tick++) test.runAtTickTime(tick, () -> {
            if (step[0] == -1) {
                var pending = EternityArena.layout(end);
                if (pending == null || arena.rollback(end, pending.encounter(), false)) step[0] = 0;
            } else if (step[0] == 0) {
                var result = arena.form(end, encounter, owner, podium, 70, 112, 360, false, false);
                test.assertTrue(result != EternityArena.Result.FAILED, "Safe construction required: " + arena.obstruction());
                if (result != EternityArena.Result.READY) return;
                test.assertTrue(arena.alive() == 10, "Exactly ten managed crystals");
                cage[0] = EternityArena.layout(end).towers().stream().filter(t -> t.spike().isGuarded()).findFirst().orElseThrow()
                        .crystal().offset(2, -1, 2);
                test.assertTrue(end.getBlockState(cage[0]).is(Blocks.IRON_BARS), "Guarded Crystal has a cage");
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
                end.setBlockAndUpdate(edited[0], Blocks.GOLD_BLOCK.defaultBlockState());
                step[0] = 1;
            } else if (step[0] == 1 && arena.rollback(end, encounter, false)) {
                test.assertTrue(EternityArena.layout(end) == null, "No layout or tickets remain after rollback");
                test.assertTrue(end.getBlockState(edited[0]).is(Blocks.GOLD_BLOCK), "Rollback preserves a later player edit");
                test.assertTrue(end.getBlockState(podium.offset(38, -1, 0)).isAir(), "Artificial foundation is rolled back");
                test.assertTrue(end.getBlockState(cage[0]).isAir(), "Connected iron bars are rolled back with the crown");
                end.removeBlock(edited[0], false);
                for (var chunk : fixtureChunks) end.setChunkForced(chunk.x, chunk.z, false);
                step[0] = 2;
                test.succeed();
            }
        });
        test.runAtTickTime(1799, () -> test.assertTrue(step[0] == 2,
                "Arena transaction timed out in step " + step[0] + " at " + arena.progress()));
    }
}
