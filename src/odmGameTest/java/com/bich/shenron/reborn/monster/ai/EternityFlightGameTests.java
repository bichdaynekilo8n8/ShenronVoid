package com.bich.shenron.reborn.monster.ai;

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
public final class EternityFlightGameTests {
    @GameTest(template = "empty", batch = "eternity_flight", timeoutTicks = 30)
    public static void sweptWingFindsANewWall(GameTestHelper test) {
        var level = test.getLevel();
        var start = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 24, 2)));
        var dragon = EntityType.ENDER_DRAGON.create(level);
        test.assertTrue(dragon != null, "Dragon rig is available");
        dragon.setPos(start);
        var envelope = new FlightEnvelope(dragon, new DomainAwareness(dragon));
        var pose = FlightPose.level(0);
        var end = start.add(0, 0, -9);
        var wingBlock = BlockPos.containing(start.add(pose.wing(1, 14.25)).add(0, 0, -4));
        for (int x = -32; x <= 32; x += 16) for (int z = -32; z <= 16; z += 16)
            level.getChunk(BlockPos.containing(start).offset(x, 0, z));
        test.assertTrue(envelope.spanClear(start, pose, end, pose), "Loaded airborne passage is clear");
        level.setBlockAndUpdate(wingBlock, Blocks.OBSIDIAN.defaultBlockState());
        test.assertTrue(!envelope.spanClear(start, pose, end, pose) && envelope.blockedWing == 1,
                "Live collision sees a new obstruction at the right wingtip");
        level.removeBlock(wingBlock, false);
        test.assertTrue(envelope.spanClear(start, pose, end, pose), "Removing the wall opens the same passage");
        test.succeed();
    }
}
