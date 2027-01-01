package com.bich.shenron.reborn.monster;

import com.bich.shenron.world.ChunkAvailability;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DragonCrystals {
   private static final int PINK = -45144;

   private DragonCrystals() {
   }

   private static AABB volume(EndSpike spike) {
      int x = spike.getCenterX();
      int z = spike.getCenterZ();
      int y = spike.getHeight();
      return new AABB(x - 2, y, z - 2, x + 3, y + 4, z + 3);
   }

   static boolean loaded(ServerLevel level, EndSpike spike) {
      AABB box = volume(spike);
      return ChunkAvailability.hasChunks(level, BlockPos.containing(box.minX,box.minY,box.minZ),
            BlockPos.containing(box.maxX,box.maxY,box.maxZ));
   }

   static boolean restore(ServerLevel level, EndSpike spike, net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
      AABB area = volume(spike);
      for (var part : dragon.getSubEntities()) if (part.getBoundingBox().intersects(area)) return false;
      List<AABB> players = new ArrayList<>();
      level.players().forEach(p -> players.add(p.getBoundingBox()));
      return restore(level, spike, players);
   }

   static boolean restore(ServerLevel level, EndSpike spike, List<AABB> blockers) {
      AABB volume = volume(spike);
      if (!loaded(level,spike)) return false;

      for (AABB box : blockers) {
         if (box.intersects(volume)) {
            return false;
         }
      }

      return com.bich.shenron.reborn.world.EternityArena.get(level).restore(level, spike);
   }

   static void strikeEffects(ServerLevel level, EndSpike spike) {
      Vec3 top = new Vec3(spike.getCenterX() + 0.5, spike.getHeight() + 1.0, spike.getCenterZ() + 0.5);
      level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144), top.x, top.y + 2.0, top.z, 30, 0.4, 2.0, 0.4, 0.0);
      level.sendParticles(ParticleTypes.ELECTRIC_SPARK, top.x, top.y, top.z, 20, 0.8, 0.5, 0.8, 0.4);
      level.playSound(null, top.x, top.y, top.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 4.0F, 0.8F);
   }
}
