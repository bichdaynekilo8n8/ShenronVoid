package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.BEDSounds;
import com.bich.shenron.reborn.entity.SkyBeam;
import java.util.List;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DragonPhase3 {
   public static final int TRANSITION = 80;
   private static final int SECOND_ROAR = 40;
   private static final int FIRST_CRYSTAL = 10;
   private static final int CRYSTAL_GAP = 6;
   private static final int CRYSTAL_RETRY = 20;
   private static final int CRYSTAL_BEAM_WARNING = 6;
   private static final String ROAR = "roar";
   static final int PINK = -45144;
   static final int VIOLET = -6274817;

   private DragonPhase3() {
   }

   private static boolean switchedOn() {
      return DragonPhase2.switchedOn() && BEDConfig.on(BEDConfig.DRAGON_PHASE3);
   }

   public static boolean active(EnderDragon dragon) {
      return switchedOn() && DragonPhase2.state(dragon).phase3();
   }

   public static boolean inTransition(EnderDragon dragon) {
      Phase2 state = DragonPhase2.state(dragon);
      return switchedOn() && state.phase3() && state.phase3End() != 0L && dragon.level().getGameTime() < state.phase3End();
   }

   public static int phase(EnderDragon dragon) {
      if (active(dragon)) {
         return 3;
      } else {
         return DragonPhase2.active(dragon) ? 2 : 1;
      }
   }

   static boolean pending(EnderDragon dragon) {
      return switchedOn() && !DragonPhase2.state(dragon).phase3() && !DragonPhase2.dying(dragon);
   }

   static boolean tick(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      Phase2 state = DragonPhase2.state(dragon);
      if (!switchedOn()) {
         handBack(dragon, level, data);
         return false;
      }

      if (!state.phase3()) {
         if (dragon.getHealth() > dragon.getMaxHealth() * BEDConfig.num(BEDConfig.DRAGON_PHASE3_THRESHOLD) / 100.0F) {
            return false;
         }

         start(dragon, level, data, now);
         state = DragonPhase2.state(dragon);
      }

      if (state.phase3End() == 0L) {
         // Only towers deferred by chunk availability are eligible. Do not repopulate
         // the queue from a fresh scan after players have destroyed restored crystals.
         if (!data.crystalQueue.isEmpty()) {
            if (now >= data.restoreUntil || !BEDConfig.on(BEDConfig.DRAGON_PHASE3_CRYSTALS)) {
               data.crystalQueue.clear();
            } else if (now >= data.crystalNextAt) {
               data.crystalNextAt = now + CRYSTAL_RETRY;
               data.crystalQueue.removeIf(spike -> DragonCrystals.loaded(level,spike) && DragonCrystals.restore(level,spike,dragon));
            }
         }
         return false;
      } else if (now >= state.phase3End()) {
         finish(dragon, level, data, true);
         return false;
      } else {
         transition(dragon, level, data, (int)(now - (state.phase3End() - 80L)), state.phase3End() - now, now);
         return true;
      }
   }

   static void handBack(EnderDragon dragon, ServerLevel level, ServerData data) {
      if (DragonPhase2.state(dragon).phase3End() != 0L) {
         finish(dragon, level, data, false);
      }

      data.crystalQueue.clear();
   }

   private static void start(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      dragon.setData(BEDAttachments.PHASE2, DragonPhase2.state(dragon).withPhase3(true, now + 80L));

      DragonSkills.interrupt(dragon, level, data, now);
      data.groundUntil = -1L;
      if (dragon.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.HOLDING_PATTERN) {
         dragon.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
      }

      data.crystalQueue.clear();
      if (BEDConfig.on(BEDConfig.DRAGON_PHASE3_CRYSTALS) && level.getDragonFight() != null) {
         data.crystalQueue.addAll(com.bich.shenron.reborn.world.EternityArena.get(level).startRestoration(level));
      }

      data.crystalNextAt = now + 10L;
      MonsterStates.play(dragon, "roar", now);
      Vec3 body = DragonPhase2.body(dragon);
      DragonEffects.shockwave(level, DragonPhase2.ground(level, dragon.position()), 32.0, 2.0F);
      DragonEffects.plasmaBurst(level, body, 10.0, 2.0F);
      DragonEffects.shake(level, body, 96.0, 1.5F, 40);
      DragonPhase2.send(level, ParticleTypes.FLASH, body, 3, Vec3.ZERO, 0.0);
      level.playSound(null, body.x, body.y, body.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 10.0F, 0.4F);
      level.playSound(null, body.x, body.y, body.z, (SoundEvent)BEDSounds.PHASE3.value(), SoundSource.HOSTILE, 8.0F, 1.0F);
      DragonSkills.debug(level, "phase3_start", null);
   }

   private static void transition(EnderDragon dragon, ServerLevel level, ServerData data, int age, long ticksLeft, long now) {
      ServerData.intelligence(dragon).flight.transition(dragon);
      dragon.setHealth(dragon.getHealth() + (dragon.getMaxHealth() - dragon.getHealth()) / (float)Math.max(1L, ticksLeft));
      Vec3 body = DragonPhase2.body(dragon);

      for (int k = 0; k < 12; k++) {
         double a = age * -0.45 + k * Math.PI / 6.0;
         double r = 12.0 - age % 20 * 0.45;
         Vec3 from = body.add(Math.cos(a) * r, Math.sin(age * 0.25 + k) * 4.0, Math.sin(a) * r);
         Vec3 in = body.subtract(from).normalize();
         ParticleOptions p = (ParticleOptions)(k % 3 == 0
            ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -6274817)
            : (k % 3 == 1 ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144) : ParticleTypes.REVERSE_PORTAL));
         DragonPhase2.send(level, p, from, 0, in, r * 0.1);
      }

      DragonPhase2.send(level, ParticleTypes.ELECTRIC_SPARK, body, 10, new Vec3(3.0, 2.0, 3.0), 0.4);
      if (age % 8 == 0) {
         DragonPhase2.send(level, ParticleTypes.END_ROD, body, 30, new Vec3(2.0, 1.2, 2.0), 0.45);
      }

      if (age == 40) {
         MonsterStates.play(dragon, "roar", now);
         level.playSound(null, body.x, body.y, body.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 10.0F, 0.6F);
         DragonEffects.shockwave(level, DragonPhase2.ground(level, dragon.position()), 20.0, 1.2F);
         DragonEffects.shake(level, body, 96.0, 0.8F, 20);
      }

      if (!data.crystalQueue.isEmpty() && now >= data.crystalNextAt) {
         EndSpike spike = data.crystalQueue.removeFirst();
         data.crystalNextAt = now + 6L;
         Vec3 top = new Vec3(spike.getCenterX() + 0.5, spike.getHeight() + 1.0, spike.getCenterZ() + 0.5);
         if (!DragonCrystals.loaded(level,spike)) {
            data.crystalQueue.add(spike);
            return;
         }
         SkyBeam restoreBeam = new SkyBeam(level, dragon, top, 6, true).onImpact(() -> {
            if (dragon.isRemoved() || dragon.level() != level || DragonPhase2.dying(dragon)) return;
            if (DragonCrystals.loaded(level,spike)) DragonCrystals.strikeEffects(level, spike);
            if (!DragonCrystals.restore(level, spike,dragon) && (inTransition(dragon) || level.getGameTime() < data.restoreUntil)) {
               data.crystalQueue.add(spike);
               data.crystalNextAt = Math.max(data.crystalNextAt, level.getGameTime() + 20L);
            }
         });
         if (level.addFreshEntity(restoreBeam)) data.ai.track(restoreBeam);
         else data.crystalQueue.add(spike);
      }
   }

   private static void finish(EnderDragon dragon, ServerLevel level, ServerData data, boolean normal) {
      dragon.setData(BEDAttachments.PHASE2, DragonPhase2.state(dragon).withPhase3(true, 0L));

      if (normal) {
         data.restoreUntil = com.bich.shenron.reborn.world.EternityArena.get(level).restoreUntil();
         data.crystalNextAt = level.getGameTime() + CRYSTAL_RETRY;
         data.crystalQueue.removeIf(spike -> {
            if (!DragonCrystals.loaded(level, spike)) return false;
            return DragonCrystals.restore(level,spike,dragon);
         });
      } else {
         data.crystalQueue.clear();
      }
      if (normal && !DragonPhase2.dying(dragon)) {
         dragon.setHealth(dragon.getMaxHealth());
         if (dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.HOLDING_PATTERN) {
            dragon.getPhaseManager().getCurrentPhase().begin();
         }

         Vec3 body = DragonPhase2.body(dragon);
         DragonPhase2.send(level, ParticleTypes.FLASH, body, 3, Vec3.ZERO, 0.0);
         DragonEffects.plasmaBurst(level, body, 8.0, 1.5F);
         DragonSkills.debug(level, "phase3_ready", null);
      }
   }

   static void aura(EnderDragon dragon, ServerLevel level, long now) {
      Vec3 body = DragonPhase2.body(dragon);

      for (int k = 0; k < 2; k++) {
         double a = (k == 0 ? now : -now) * 0.15 + k * Math.PI;
         Vec3 at = body.add(Math.cos(a) * 6.0, Math.sin(now * 0.07 + k) * 1.5, Math.sin(a) * 6.0);
         DragonPhase2.send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, k == 0 ? -45144 : -6274817), at, 1, Vec3.ZERO, 0.0);
      }

      DragonPhase2.send(level, ParticleTypes.ELECTRIC_SPARK, body, 2, new Vec3(3.0, 1.5, 3.0), 0.05);
      if (now % 2L == 0L) {
         DragonPhase2.send(
            level,
            ParticleTypes.DRAGON_BREATH,
            body.add(
               (dragon.getRandom().nextDouble() - 0.5) * 6.0, (dragon.getRandom().nextDouble() - 0.5) * 2.0, (dragon.getRandom().nextDouble() - 0.5) * 6.0
            ),
            0,
            new Vec3(0.0, 1.0, 0.0),
            0.08
         );
      }

      if (now % 4L == 0L) {
         DragonPhase2.send(level, ParticleTypes.END_ROD, body, 1, new Vec3(2.5, 1.0, 2.5), 0.02);
      }

      if (now % 20L == 0L) {
         for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12.0;
            DragonPhase2.send(
               level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144), body.add(Math.cos(a) * 7.0, 0.0, Math.sin(a) * 7.0), 1, Vec3.ZERO, 0.0
            );
         }
      }
   }

   static String selfTest(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      if (!switchedOn()) {
         return "phase3 off";
      }

      dragon.invulnerableTime = 0;
      dragon.hurt(level.damageSources().explosion(null, null), 10000.0F);
      float afterBlow = dragon.getHealth();
      boolean holds = DragonPhase2.tick(dragon, level, data, now);
      boolean started = active(dragon) && holds && inTransitionAt(dragon, now);
      DragonPhase2.tick(dragon, level, data, now + 80L);
      DragonOrb.recall(dragon, data);
      CompoundTag old = new CompoundTag();
      old.putBoolean("active", true);
      old.putLong("transition_end", 0L);
      boolean decoded = Phase2.CODEC.codec().parse(NbtOps.INSTANCE, old).result().map(Phase2::phase3).orElse(true);
      EndSpike fake = new EndSpike(0, 0, 2, 80, true);
      boolean blocked = DragonCrystals.restore(level, fake, List.of(new AABB(0.2, 80.0, 0.2, 0.8, 81.8, 0.8)));

      for (int cx = -3; cx <= 2; cx++) {
         for (int cz = -3; cz <= 2; cz++) {
            level.getChunk(cx, cz);
         }
      }

      SkyBeam beam = DragonLaserRain.spawn(dragon, level, data);
      boolean beamSpawned = beam != null && beam.isAlive();
      if (beam != null) {
         beam.discard();
      }

      String keeps = SkyBeam.keeps(dragon, false, true) + "/" + SkyBeam.keeps(dragon, false, false) + "/" + SkyBeam.keeps(dragon, true, false);
      return "phase3: health after killing blow="
         + afterBlow
         + ", started="
         + started
         + ", healed="
         + (dragon.getHealth() == dragon.getMaxHealth())
         + ", transition over="
         + (DragonPhase2.state(dragon).phase3End() == 0L)
         + ", old save decodes phase3="
         + decoded
         + ", blocked tower restore="
         + blocked
         + ", rain 2 s spawns="
         + DragonLaserRain.spawnCount(data, 2.0)
         + ", rain beam spawned="
         + beamSpawned
         + ", beam stays rain on/off/cosmetic="
         + keeps;
   }

   private static boolean inTransitionAt(EnderDragon dragon, long now) {
      Phase2 state = DragonPhase2.state(dragon);
      return state.phase3End() != 0L && now < state.phase3End();
   }
}
