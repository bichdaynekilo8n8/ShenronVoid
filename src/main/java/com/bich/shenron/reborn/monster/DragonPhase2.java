package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.BEDConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

public final class DragonPhase2 {
   public static final int TRANSITION = 60;
   private static final int SECOND_ROAR = 30;
   private static final String ROAR = "roar";
   private static final int GREEN = -11665472;
   private static final int VIOLET = -6274817;

   private DragonPhase2() {
   }

   public static void register() {
      NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, DragonPhase2::onIncomingDamage);
   }

   static boolean switchedOn() {
      return MonsterKind.ENDER_DRAGON.enabled() && BEDConfig.on(BEDConfig.DRAGON_PHASE2);
   }

   static Phase2 state(EnderDragon dragon) {
      return dragon.hasData(BEDAttachments.PHASE2) ? (Phase2)dragon.getData(BEDAttachments.PHASE2) : Phase2.NONE;
   }

   public static boolean active(EnderDragon dragon) {
      return switchedOn() && state(dragon).active();
   }

   public static boolean inTransition(EnderDragon dragon) {
      Phase2 state = state(dragon);
      return switchedOn() && state.active() && state.transitionEnd() != 0L && dragon.level().getGameTime() < state.transitionEnd();
   }

   public static boolean orbOut(EnderDragon dragon) {
      return active(dragon) && state(dragon).orbOut();
   }

   private static boolean pending(EnderDragon dragon) {
      return switchedOn() && !state(dragon).active() && !dying(dragon);
   }

   static boolean dying(EnderDragon dragon) {
      return dragon.isDeadOrDying() || dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING;
   }

   static boolean tick(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      Phase2 state = state(dragon);
      if (switchedOn() && !dying(dragon)) {
         if (!state.active()) {
            if (dragon.getHealth() > dragon.getMaxHealth() * BEDConfig.num(BEDConfig.DRAGON_PHASE2_THRESHOLD) / 100.0F) {
               return false;
            }

            start(dragon, level, data, now);
            state = state(dragon);
         }

         if (state.transitionEnd() == 0L) {
            if (DragonPhase3.tick(dragon, level, data, now)) {
               return true;
            }

            DragonLaserRain.tick(dragon, level, data, now);
            if (DragonPhase3.active(dragon)) {
               DragonPhase3.aura(dragon, level, now);
            } else {
               aura(dragon, level, now);
            }

            DragonOrb.tick(dragon, level, data, now);
            return false;
         } else if (now >= state.transitionEnd()) {
            finish(dragon, level);
            return false;
         } else {
            transition(dragon, level, (int)(now - (state.transitionEnd() - 60L)), state.transitionEnd() - now);
            return true;
         }
      } else {
         if (state.transitionEnd() != 0L) {
            finish(dragon, level);
         }

         DragonPhase3.handBack(dragon, level, data);
         if (data.orb != null || state.orbOut()) {
            DragonOrb.recall(dragon, data);
         }

         return false;
      }
   }

   private static void start(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      dragon.setData(BEDAttachments.PHASE2, new Phase2(true, now + 60L, false, false, 0L));

      DragonSkills.interrupt(dragon, level, data, now);
      data.groundUntil = -1L;
      if (dragon.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.HOLDING_PATTERN) {
         dragon.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
      }

      MonsterStates.play(dragon, "roar", now);
      Vec3 body = body(dragon);
      DragonEffects.shockwave(level, ground(level, dragon.position()), 24.0, 1.5F);
      DragonEffects.plasmaBurst(level, body, 8.0, 1.5F);
      DragonEffects.shake(level, body, 80.0, 1.2F, 30);
      level.playSound(null, body.x, body.y, body.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 10.0F, 0.5F);
      level.playSound(null, body.x, body.y, body.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 6.0F, 0.6F);
      level.playSound(null, body.x, body.y, body.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 6.0F, 0.5F);
      DragonSkills.debug(level, "phase2_start", null);
   }

   private static void transition(EnderDragon dragon, ServerLevel level, int age, long ticksLeft) {
      ServerData.intelligence(dragon).flight.transition(dragon);
      dragon.setHealth(dragon.getHealth() + (dragon.getMaxHealth() - dragon.getHealth()) / (float)Math.max(1L, ticksLeft));
      Vec3 body = body(dragon);

      for (int k = 0; k < 8; k++) {
         double a = age * 0.4 + k * Math.PI / 4.0;
         double r = 9.0 - age % 15 * 0.4;
         Vec3 from = body.add(Math.cos(a) * r, Math.sin(age * 0.3 + k) * 3.0, Math.sin(a) * r);
         Vec3 in = body.subtract(from).normalize();
         ParticleOptions p = (ParticleOptions)(k % 2 == 0 ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -11665472) : ParticleTypes.REVERSE_PORTAL);
         send(level, p, from, 0, in, r * 0.1);
      }

      send(level, ParticleTypes.ELECTRIC_SPARK, body, 6, new Vec3(2.5, 1.5, 2.5), 0.3);
      if (age % 10 == 0) {
         send(level, ParticleTypes.END_ROD, body, 20, new Vec3(1.5, 1.0, 1.5), 0.35);
      }

      if (age == 30) {
         MonsterStates.play(dragon, "roar", level.getGameTime());
         level.playSound(null, body.x, body.y, body.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 10.0F, 0.7F);
         DragonEffects.shake(level, body, 80.0, 0.6F, 20);
      }
   }

   private static void finish(EnderDragon dragon, ServerLevel level) {
      dragon.setData(BEDAttachments.PHASE2, state(dragon).withTransitionEnd(0L));

      if (!dying(dragon)) {
         if (switchedOn()) {
            dragon.setHealth(dragon.getMaxHealth());
         }

         if (dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.HOLDING_PATTERN) {
            dragon.getPhaseManager().getCurrentPhase().begin();
         }

         Vec3 body = body(dragon);
         send(level, ParticleTypes.FLASH, body, 2, Vec3.ZERO, 0.0);
         level.playSound(null, body.x, body.y, body.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 6.0F, 0.6F);
         DragonSkills.debug(level, "phase2_ready", null);
      }
   }

   private static void aura(EnderDragon dragon, ServerLevel level, long now) {
      if (now % 2L == 0L) {
         Vec3 body = body(dragon);

         for (int k = 0; k < 2; k++) {
            double a = now * 0.12 + k * Math.PI;
            Vec3 at = body.add(Math.cos(a) * 5.0, Math.sin(now * 0.05 + k) * 1.2, Math.sin(a) * 5.0);
            send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, k == 0 ? -11665472 : -6274817), at, 1, Vec3.ZERO, 0.0);
         }

         send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -6274817), body, 1, new Vec3(3.0, 1.5, 3.0), 0.0);
         send(level, ParticleTypes.WITCH, body, 1, new Vec3(3.0, 1.0, 3.0), 0.0);
         if (now % 6L == 0L) {
            send(level, ParticleTypes.END_ROD, body, 1, new Vec3(2.5, 1.0, 2.5), 0.02);
         }
      }
   }

   private static void onIncomingDamage(LivingIncomingDamageEvent event) {
      LivingEntity target = event.getEntity();
      boolean bypass = event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY);
      if (!bypass && target instanceof net.minecraft.server.level.ServerPlayer p
            && event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.AreaEffectCloud cloud
            && cloud.getOwner() instanceof EnderDragon owner && com.bich.shenron.reborn.BetterEnderDragon.active(owner)
            && (!com.bich.shenron.reborn.monster.ai.DomainAwareness.allows(owner, p)
                  || dying(owner) || inTransition(owner) || DragonPhase3.inTransition(owner)
                  || !ServerData.intelligence(owner).claim(p,com.bich.shenron.reborn.monster.ai.Action.FIREBALL,p.level().getGameTime()))) {
         event.setCanceled(true);
         return;
      }
      if (event.getSource().getEntity() instanceof EnderDragon attacker
            && com.bich.shenron.reborn.BetterEnderDragon.active(attacker)) {
         event.setAmount(com.bich.shenron.world.fracture.GuardianCombatConfig.scaled(
               com.bich.shenron.world.fracture.RelicEnergy.ETERNITY, DragonPhase3.phase(attacker), event.getAmount()));
      }
      if (target instanceof EnderDragon dragon && !bypass && com.bich.shenron.reborn.BetterEnderDragon.active(dragon)) {
         if (inTransition(dragon) || DragonPhase3.inTransition(dragon)) {
            event.setCanceled(true);
         } else if ((pending(dragon) || DragonPhase3.pending(dragon)) && event.getAmount() >= dragon.getHealth()) {
            event.setAmount(Math.max(0.0F, dragon.getHealth() - 1.0F));
         }
      }
   }

   public static String selfTest(EnderDragon dragon, ServerLevel level) {
      if (!switchedOn()) {
         return "phase2 off";
      }

      boolean laserBefore = DragonSkills.CrystalLaser.allowed(dragon);
      dragon.hurt(level.damageSources().explosion(null, null), 10000.0F);
      float afterBlow = dragon.getHealth();
      long now = level.getGameTime();
      ServerData data = ServerData.of(dragon);
      boolean holds = tick(dragon, level, data, now);
      boolean started = active(dragon) && holds;
      boolean laserInTransition = DragonSkills.CrystalLaser.allowed(dragon);
      tick(dragon, level, data, now + 60L);
      String laser = "laser allowed before/transition/after=" + laserBefore + "/" + laserInTransition + "/" + DragonSkills.CrystalLaser.allowed(dragon) + "; ";
      return laser
         + "health after killing blow="
         + afterBlow
         + ", started="
         + started
         + ", healed="
         + (dragon.getHealth() == dragon.getMaxHealth())
         + ", transition over="
         + (state(dragon).transitionEnd() == 0L)
         + "; "
         + DragonOrb.selfTest(dragon, level, data, now + 60L + 1L)
         + "; "
         + DragonPhase3.selfTest(dragon, level, data, now + 60L + 2L);
   }

   static Vec3 body(EnderDragon dragon) {
      return dragon.position().add(0.0, 1.5, 0.0);
   }

   static Vec3 ground(ServerLevel level, Vec3 at) {
      if (!level.hasChunkAt(BlockPos.containing(at))) return at;
      BlockPos top = level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
      return top.getY() > level.getMinBuildHeight() && !(top.getY() > at.y + 1.0) ? new Vec3(at.x, top.getY(), at.z) : at;
   }

   static void send(ServerLevel level, ParticleOptions particle, Vec3 at, int count, Vec3 spread, double speed) {
      level.sendParticles(particle, at.x, at.y, at.z, count, spread.x, spread.y, spread.z, speed);
   }
}
