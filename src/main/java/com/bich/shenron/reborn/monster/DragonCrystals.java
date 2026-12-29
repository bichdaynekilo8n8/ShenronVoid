package com.bich.shenron.reborn.monster;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DragonCrystals {
   private static final int PINK = -45144;

   private DragonCrystals() {
   }

   static List<EndSpike> missing(ServerLevel level) {
      List<EndSpike> out = new ArrayList<>();

      for (EndSpike spike : SpikeFeature.getSpikesForLevel(level)) {
         if (level.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox()).isEmpty()) {
            out.add(spike);
         }
      }

      return out;
   }

   private static AABB volume(EndSpike spike) {
      int x = spike.getCenterX();
      int z = spike.getCenterZ();
      int y = spike.getHeight();
      return new AABB(x - 2, y, z - 2, x + 3, y + 4, z + 3);
   }

   static boolean loaded(ServerLevel level, EndSpike spike) {
      AABB box = volume(spike);
      return level.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),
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

      if (!level.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox()).isEmpty()) {
         return true;
      }

      int cx = spike.getCenterX();
      int cz = spike.getCenterZ();
      int top = spike.getHeight();
      if (spike.isGuarded()) {
         MutableBlockPos pos = new MutableBlockPos();

         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               for (int dy = 0; dy <= 3; dy++) {
                  boolean isXSide = Mth.abs(dx) == 2;
                  boolean isZSide = Mth.abs(dz) == 2;
                  boolean roof = dy == 3;
                  if (isXSide || isZSide || roof) {
                     boolean xEdge = dx == -2 || dx == 2 || roof;
                     boolean zEdge = dz == -2 || dz == 2 || roof;
                     BlockState state = (BlockState)((BlockState)((BlockState)((BlockState)Blocks.IRON_BARS
                                 .defaultBlockState()
                                 .setValue(IronBarsBlock.NORTH, xEdge && dz != -2))
                              .setValue(IronBarsBlock.SOUTH, xEdge && dz != 2))
                           .setValue(IronBarsBlock.WEST, zEdge && dx != -2))
                        .setValue(IronBarsBlock.EAST, zEdge && dx != 2);
                     level.setBlock(pos.set(cx + dx, top + dy, cz + dz), state, 3);
                  }
               }
            }
         }
      }

      EndCrystal crystal = (EndCrystal)EntityType.END_CRYSTAL.create(level);
      if (crystal == null) {
         return true;
      }

      crystal.moveTo(cx + 0.5, top + 1, cz + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
      level.addFreshEntity(crystal);
      BlockPos at = crystal.blockPosition();
      level.setBlock(at.below(), Blocks.BEDROCK.defaultBlockState(), 3);
      level.setBlock(at, FireBlock.getState(level, at), 3);
      Vec3 c = Vec3.atCenterOf(at);
      level.sendParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
      level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 30, 0.6, 0.8, 0.6, 0.2);
      level.playSound(null, c.x, c.y, c.z, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.HOSTILE, 4.0F, 0.6F);
      return true;
   }

   static void strikeEffects(ServerLevel level, EndSpike spike) {
      Vec3 top = new Vec3(spike.getCenterX() + 0.5, spike.getHeight() + 1.0, spike.getCenterZ() + 0.5);
      level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144), top.x, top.y + 2.0, top.z, 30, 0.4, 2.0, 0.4, 0.0);
      level.sendParticles(ParticleTypes.ELECTRIC_SPARK, top.x, top.y, top.z, 20, 0.8, 0.5, 0.8, 0.4);
      level.playSound(null, top.x, top.y, top.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 4.0F, 0.8F);
   }
}
