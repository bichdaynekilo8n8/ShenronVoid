package com.bich.shenron.reborn.monster;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class DragonCombatGameTests {
    @GameTest(template = "empty", batch = "eternity_flight", timeoutTicks = 30)
    public static void tacticalBeamStopsAtFreshPillar(GameTestHelper test) {
        var level = test.getLevel();
        var wall = test.absolutePos(new BlockPos(2, 20, 2));
        var from = Vec3.atCenterOf(wall.offset(-5, 0, 0));
        var target = Vec3.atCenterOf(wall.offset(5, 0, 0));
        level.getChunk(BlockPos.containing(from));
        level.getChunk(BlockPos.containing(target));
        var dragon = EntityType.ENDER_DRAGON.create(level);
        test.assertTrue(dragon != null, "Dragon rig is available");
        dragon.setPos(from);
        test.assertTrue(DragonTactics.clip(dragon, level, from, target).equals(target), "Open lane reaches the lock");
        level.setBlockAndUpdate(wall, Blocks.OBSIDIAN.defaultBlockState());
        test.assertTrue(DragonTactics.clip(dragon, level, from, target).x <= wall.getX(),
                "The damage ray clips at the outer face of a new pillar");
        level.removeBlock(wall, false);
        test.succeed();
    }

    @GameTest(template = "empty", batch = "eternity_flight", timeoutTicks = 30)
    public static void crossEscapeRequiresSupportAndClearance(GameTestHelper test) {
        var level = test.getLevel();
        var feet = test.absolutePos(new BlockPos(2, 20, 2));
        var point = Vec3.atBottomCenterOf(feet).add(0,.08,0);
        test.assertTrue(!DragonTactics.walkable(level, point), "An airborne route is not an escape lane");
        level.setBlockAndUpdate(feet.below(), Blocks.END_STONE.defaultBlockState());
        test.assertTrue(DragonTactics.walkable(level, point), "A supported column has room to run");
        level.setBlockAndUpdate(feet.above(), Blocks.OBSIDIAN.defaultBlockState());
        test.assertTrue(!DragonTactics.walkable(level, point), "Low ceilings close that escape lane");
        level.removeBlock(feet.above(), false);
        level.removeBlock(feet.below(), false);
        test.succeed();
    }
}
