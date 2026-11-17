package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class AwakeningGazeGameTests {
    private static void gaze(GameTestHelper h, int destination) {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(14003 + destination * 400, 100, 3));
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++)
            level.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        for (int x = (at.getX() - 24) >> 4; x <= (at.getX() + 24) >> 4; x++)
            for (int z = (at.getZ() - 24) >> 4; z <= (at.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var killer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GazeKiller" + destination));
        var closer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GazeCloser" + destination));
        for (var p : new FakePlayer[]{killer, closer}) {
            p.setGameMode(GameType.CREATIVE); p.setNoGravity(true);
            p.setPos(origin.add(0, 0, p == killer ? 14 : 3)); level.addNewPlayer(p);
        }
        var initial = ModEntities.SHENRON.get().create(level);
        initial.setPos(origin); initial.configurePhaseForCommand(destination - 1, null); level.addFreshEntity(initial);
        var source = initial.damageSources().playerAttack(killer);
        if (destination == 2) h.assertTrue(initial.awakenInsteadOfDying(source), "Phase 2 starts");
        else if (destination == 3) h.assertTrue(initial.enterPhaseThreeInsteadOfDying(source), "Phase 3 starts");
        else if (destination == 4) h.assertTrue(initial.enterPhaseFourInsteadOfDying(source), "Phase 4 starts");
        else {
            var body = initial.getPhaseFourLindver();
            h.assertTrue(body != null, "command fixture has a real linked body");
            body.restorePhaseFourEncounter(1, 0);
            body.setLastHurtByMob(killer);
            body.setHealth(0); body.die(source);
        }
        var state = new Object() { ShenronBossEntity b = initial; boolean reloaded, fallback, absent; int frames; };
        h.onEachTick(() -> {
            var b = state.b;
            if (b.getCombatPhase() != destination && destination == 5) return;
            if (b.hasCinematicPose()) {
                int t = b.getCinematicElapsed();
                state.frames++;
                if (t < 105) h.assertTrue(b.getAwakeningGazeTargetUUID().filter(killer.getUUID()::equals).isPresent(), "finisher wins over the closer player; identity stays locked");
                h.assertTrue(Math.abs(Mth.wrapDegrees(b.getYHeadRot() - b.yBodyRot)) <= 70.01, "neck yaw is bounded");
                h.assertTrue(Math.abs(b.getXRot()) <= 80.01, "pitch remains anatomical");
                h.assertTrue(b.getTarget() == null && !b.isComboAttackActive(), "gaze never acquires a combat target");
                Vec3 anchor = destination == 5 ? b.getRebirthAnchor() : origin;
                h.assertTrue(Math.abs(b.getX() - anchor.x) < .01 && Math.abs(b.getZ() - anchor.z) < .01, "gaze preserves the existing cinematic anchor");
                double angle = t < 15 ? 0 : t < 30 ? Math.PI : t < 45 ? Math.PI / 2 : t < 60 ? -Math.PI / 2 : t * .06;
                killer.setPos(origin.add(Math.sin(angle) * 14, t >= 60 ? 12 + Math.sin(t * .1) * 5 : 0, Math.cos(angle) * 14));
                if (!state.reloaded && t >= 35) {
                    var tag = b.saveWithoutId(new CompoundTag()); b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    state.b = ModEntities.SHENRON.get().create(level); state.b.load(tag); level.addFreshEntity(state.b);
                    h.assertTrue(state.b.getAwakeningGazeTargetUUID().filter(killer.getUUID()::equals).isPresent(), "reload retains target UUID");
                    var replica = ModEntities.SHENRON.get().create(level);
                    replica.getEntityData().assignValues(state.b.getEntityData().getNonDefaultValues());
                    h.assertTrue(replica.getAwakeningGazeTargetUUID().equals(state.b.getAwakeningGazeTargetUUID()), "late tracking receives the same target");
                    state.reloaded = true; return;
                }
                if (!state.fallback && t >= 105) { killer.setGameMode(GameType.SPECTATOR); state.fallback = true; }
                if (t > 107 && t < 120) h.assertTrue(b.getAwakeningGazeTargetUUID().filter(closer.getUUID()::equals).isPresent(), "invalid target falls back to nearest valid player");
                if (!state.absent && t >= 120) { closer.setGameMode(GameType.SPECTATOR); state.absent = true; }
                if (t > 122) h.assertTrue(b.getAwakeningGazeTargetUUID().isEmpty(), "no valid player releases the identity without movement");
                return;
            }
            h.assertTrue(state.frames > 100 && state.reloaded && state.fallback && state.absent, "all gaze scenarios ran");
            h.assertTrue(!b.hasAwakeningGaze() && b.getAwakeningGazeTargetUUID().isEmpty(), "handoff clears gaze ownership");
            level.removePlayerImmediately(killer, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(closer, Entity.RemovalReason.DISCARDED);
            b.discard(); h.succeed();
        });
    }

    @GameTest(template="empty", timeoutTicks=650) public static void silverGaze(GameTestHelper h) { gaze(h, 2); }
    @GameTest(template="empty", timeoutTicks=650) public static void abyssalGaze(GameTestHelper h) { gaze(h, 3); }
    @GameTest(template="empty", timeoutTicks=650) public static void invocationGaze(GameTestHelper h) { gaze(h, 4); }
    @GameTest(template="empty", timeoutTicks=650) public static void sovereignGaze(GameTestHelper h) { gaze(h, 5); }
}
