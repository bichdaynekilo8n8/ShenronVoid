package com.bich.shenron.reborn.monster;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.entity.VoidOrb;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.Vec3;

final class DragonOrb {
   private static final double POST_HEIGHT = 14.0;
   private static final int TAIL_TIP = 5;

   private DragonOrb() {
   }

   static void tick(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      if (!BEDConfig.on(BEDConfig.DRAGON_ORB)) {
         recall(dragon, data);
      } else {
         VoidOrb orb = data.orb;
         if (orb != null) {
            if (!orb.isRemoved()) {
               return;
            }

            data.orb = null;
            double respawn = BEDConfig.num(BEDConfig.DRAGON_ORB_RESPAWN);
            data.orbLaunchAt = now + Math.max(20, Math.round(respawn * 20.0
                  * com.bich.shenron.reborn.monster.ai.Config.cooldownScale(DragonPhase3.phase(dragon))));
            setOrbOut(dragon, false);
            if (orb.getRemovalReason() == RemovalReason.KILLED) {
               DragonSkills.debug(level, "orb_destroyed", null, Math.round(respawn));
            }
         }

         if (now >= data.orbLaunchAt) {
            launch(dragon, level, data);
         }
      }
   }

   private static void launch(EnderDragon dragon,ServerLevel level,ServerData data) {
      launch(dragon,level,data,false);
   }

   private static void launch(EnderDragon dragon,ServerLevel level,ServerData data,boolean fixture) {
      // Orbs are transient, one reference per owner. Never scan the outer island for duplicates.
      var center = net.minecraft.world.level.levelgen.feature.EndPodiumFeature.getLocation(dragon.getFightOrigin());
      data.orbLaunchAt = level.getGameTime() + 20;
      if (!ChunkAvailability.hasChunk(level, center)) return;

      Vec3 from=dragon.getSubEntities()[TAIL_TIP].getBoundingBox().getCenter();
      Vec3 post=fixture?Vec3.atBottomCenterOf(level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES,center))
            .add(0,POST_HEIGHT,0):data.ai.orbPost(dragon,level,level.getGameTime());
      if (post==null) return;
      VoidOrb orb = new VoidOrb(level, dragon, from, post);
      if (level.addFreshEntity(orb)) {
         data.orb = orb;
         setOrbOut(dragon, true);
         DragonEffects.plasmaBurst(level,from,2.5,.55f);
         level.playSound(null, from.x, from.y, from.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 4.0F, 1.4F);
         level.playSound(null, from.x, from.y, from.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 4.0F, 0.6F);
         DragonSkills.debug(level, "orb_launch", null);
      }
   }

   static void recall(EnderDragon dragon, ServerData data) {
      if (data.orb != null) {
         data.orb.discard();
         data.orb = null;
      }

      data.orbLaunchAt = 0L;
      setOrbOut(dragon, false);
   }

   private static void setOrbOut(EnderDragon dragon, boolean out) {
      Phase2 state = (Phase2)dragon.getData(BEDAttachments.PHASE2);
      if (state.orbOut() != out) {
         dragon.setData(BEDAttachments.PHASE2, state.withOrbOut(out));

      }
   }

   static String selfTest(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      if (BEDConfig.on(BEDConfig.DRAGON_ORB)) launch(dragon,level,data,true);
      VoidOrb orb = data.orb;
      if (orb == null) {
         return "orb not launched";
      }

      boolean immune = !orb.hurt(level.damageSources().mobAttack(dragon), 1000.0F);
      boolean deployed = ((Phase2)dragon.getData(BEDAttachments.PHASE2)).orbOut();
      recall(dragon, data);
      return "orb launched=true, deployed flag="
         + deployed
         + ", immune to the dragon="
         + immune
         + ", recalled="
         + orb.isRemoved()
         + ", targets phase2/phase3 cap="
         + VoidOrb.targetCap(false)
         + "/"
         + VoidOrb.targetCap(true);
   }
}
