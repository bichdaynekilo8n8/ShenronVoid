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
    @GameTest(template = "empty", batch = "eternity_flight", timeoutTicks = 40)
    public static void handoffKeepsLowCourseTowardMovingPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(2, 30, 2));
        var aim = Vec3.atBottomCenterOf(origin);
        var dragon = EntityType.ENDER_DRAGON.create(level);
        test.assertTrue(dragon != null, "Dragon rig is available");
        dragon.setFightOrigin(origin);
        dragon.setPos(aim.add(0, 13, 34));
        for (int x = -32; x <= 32; x += 16) for (int z = -16; z <= 64; z += 16)
            level.getChunk(origin.offset(x, 0, z));

        var arena = new DomainAwareness(dragon);
        var graph = new DragonFlightGraph(arena.center, arena.radius, arena.layout);
        var envelope = new FlightEnvelope(dragon, arena);
        var pose = FlightPose.level(0);
        var contact = new Perception.Contact(java.util.UUID.randomUUID());
        contact.memory = new CombatMemory.Profile();
        contact.visible = true;
        contact.angle = 1;
        contact.pos = aim;
        long now = level.getGameTime();
        var first = graph.choose(dragon, envelope, pose, arena, contact, null, 3, now);
        test.assertTrue(first.waypoint().y - aim.y >= 6 && first.waypoint().y - aim.y <= 14,
                "The approach uses the target's low altitude band");
        test.assertTrue(first.waypoint().distanceToSqr(aim) < dragon.position().distanceToSqr(aim),
                "The approach closes on the target");

        graph.handoff();
        contact.pos = aim.add(13, 0, 0);
        var next = graph.choose(dragon, envelope, pose, arena, contact, null, 3, now + 1);
        test.assertTrue(next.look().equals(contact.pos) && next.waypoint().distanceToSqr(contact.pos) < 24 * 24,
                "Handoff replans toward the moving target, without a climb or outer lap");
        test.succeed();
    }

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
