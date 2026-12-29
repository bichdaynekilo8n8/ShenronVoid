package com.bich.shenron.reborn.client;

import com.bich.shenron.client.renderer.BossCombatVfx;
import com.bich.shenron.client.renderer.SharedVfx;
import com.bich.shenron.reborn.network.BurstPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Committed landing and plasma detonation cues sent by DragonEffects. */
final class BurstParticles {
   private static final UUID DRAGON_CUES = new UUID(0x455445524e495459L, 0x445241474f4e0000L);
   private static final Vec3 UP = new Vec3(0, 1, 0);

   static void receive(BurstPayload effect) {
      var level = Minecraft.getInstance().level;
      if (level == null || level.dimension() != Level.END) return;
      double size = effect.radius(), force = effect.scale();
      var point = new Vec3(effect.x(), effect.y(), effect.z());
      if (!Double.isFinite(point.lengthSqr()) || !(size > 0 && size <= 256) || !(force > 0 && force <= 8)) return;
      var at = point.add(0, .065, 0);
      var ground = level.getBlockState(BlockPos.containing(point.add(0, -.16, 0)));
      long tick = level.getGameTime();
      long serial = Long.rotateLeft(tick, 24) ^ point.hashCode() ^ (effect.plasma() ? 1L << 62 : 0);
      var profile = SharedVfx.Profile.ETERNITY;
      var contact = new SharedVfx.Contact(at, UP, ground.isAir() ? null : ground, Math.clamp(force * 1.35, .5, 4));
      BossCombatVfx.cue(level, "impact", DRAGON_CUES, serial, tick, at, 21,
            Math.clamp(size * (effect.plasma() ? .53 : .38), .6, 3.6), contact, !ground.isAir(), profile);
      if (!ground.isAir()) BossCombatVfx.cue(level, "shockwave", DRAGON_CUES, serial, tick, at, 25,
            size, null, true, profile);
   }

   private BurstParticles() {}
}
