package com.bich.shenron.reborn.entity;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.ServerData;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.DomainAwareness;
import com.bich.shenron.reborn.monster.DragonEffects;
import com.bich.shenron.reborn.monster.DragonPhase3;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class SkyBeam extends Entity {
   private static final EntityDataAccessor<Integer> DATA_WARNING = SynchedEntityData.defineId(SkyBeam.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Boolean> DATA_COSMETIC = SynchedEntityData.defineId(SkyBeam.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(SkyBeam.class, EntityDataSerializers.FLOAT);
   public static final int FADE = 10;
   public static final double HEIGHT = 60.0;
   private static final float COSMETIC_RADIUS = 1.5F;
   private static final int PINK = -45144;
   private @Nullable EnderDragon owner;
   private @Nullable Runnable onImpact;

   public SkyBeam(EntityType<? extends SkyBeam> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public SkyBeam(ServerLevel level, EnderDragon owner, Vec3 ground, int warningTicks, boolean cosmetic) {
      this((EntityType<? extends SkyBeam>)BEDEntities.SKY_BEAM.get(), level);
      this.owner = owner;
      this.entityData.set(DATA_WARNING, Math.max(1, warningTicks));
      this.entityData.set(DATA_COSMETIC, cosmetic);
      this.entityData.set(DATA_RADIUS, cosmetic ? 1.5F : (float)BEDConfig.num(BEDConfig.DRAGON_RAIN_RADIUS));
      this.setPos(ground);
   }

   public @Nullable EnderDragon owner() {
      return this.owner;
   }

   public SkyBeam onImpact(Runnable action) {
      this.onImpact = action;
      return this;
   }

   public int warningTicks() {
      return (Integer)this.entityData.get(DATA_WARNING);
   }

   public boolean cosmetic() {
      return (Boolean)this.entityData.get(DATA_COSMETIC);
   }

   public float radius() {
      return (Float)this.entityData.get(DATA_RADIUS);
   }

   protected void defineSynchedData(Builder entityData) {
      entityData.define(DATA_WARNING, 30);
      entityData.define(DATA_COSMETIC, false);
      entityData.define(DATA_RADIUS, 3.0F);
   }

   public static boolean keeps(@Nullable EnderDragon owner, boolean cosmetic, boolean rainOn) {
      return owner != null && !owner.isRemoved() && !owner.isDeadOrDying() ? cosmetic || rainOn && DragonPhase3.active(owner) : false;
   }

   public void tick() {
      super.tick();
      int warning = this.warningTicks();
      if (this.level() instanceof ServerLevel level) {
         if (!keeps(this.owner, this.cosmetic(), BEDConfig.on(BEDConfig.DRAGON_RAIN)) || owner.level() != level
               || !com.bich.shenron.reborn.BetterEnderDragon.active(owner)
               || owner.getPhaseManager().getCurrentPhase().getPhase() == net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.DYING
               || !cosmetic() && DragonPhase3.inTransition(owner)) {
            this.discard();
         } else {
            Vec3 p = this.position();
            if (this.tickCount == 1) {
               level.playSound(null, p.x, p.y, p.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.0F, 1.8F);
            }

            if (this.tickCount == warning) {
               this.impact(level);
            }

            if (this.tickCount >= warning + 10) {
               this.discard();
            }
         }
      } else {
         if (this.tickCount < warning) {
            this.clientParticles();
         }
      }
   }

   private void impact(ServerLevel level) {
      Vec3 p = this.position();
      float radius = this.radius();
      EnderDragon dragon = this.owner;
      if (!this.cosmetic() && dragon != null) {
         float damage = (float)BEDConfig.num(BEDConfig.DRAGON_RAIN_DAMAGE);

         for (ServerPlayer player : level.players()) {
            if (DomainAwareness.allows(dragon,player)) {
               double dy = player.getY() - p.y;
               double dist = Math.sqrt(Mth.square(player.getX() - p.x) + Mth.square(player.getZ() - p.z));
               if (!(dy < -3.0) && !(dy > 3.0) && !(dist > radius)) {
                  if (!DomainAwareness.exposed(level,player.blockPosition())
                        || !DomainAwareness.visible(this,p.add(0,1,0),player.getEyePosition())
                        || !ServerData.intelligence(dragon).claim(player,Action.RAIN,level.getGameTime())) continue;

                  player.hurt(this.damageSources().indirectMagic(this, dragon), damage * (float)(1.0 - 0.5 * dist / radius));
                  Vec3 out = new Vec3(player.getX() - p.x, 0.0, player.getZ() - p.z);
                  out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize();
                  player.setDeltaMovement(player.getDeltaMovement().add(out.x * 0.5, 0.3, out.z * 0.5));
                  player.hasImpulse = true;
                  player.hurtMarked = true;
               }
            }
         }
      }

      Vec3 c = p.add(0.0, 0.5, 0.0);
      send(level, ParticleTypes.FLASH, c, 1, 0.0, 0.0);
      send(level, ParticleTypes.EXPLOSION_EMITTER, c, 1, 0.0, 0.0);
      send(level, ParticleTypes.END_ROD, c, 30, radius * 0.3, 0.35);
      send(level, ParticleTypes.DRAGON_BREATH, c, 20, radius * 0.4, 0.05);
      send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144), c, 30, radius * 0.5, 0.0);
      send(level, ParticleTypes.ELECTRIC_SPARK, c, 16, radius * 0.4, 0.5);
      DragonEffects.shockwave(level, p, radius + 1.5, 0.8F);
      DragonEffects.shake(level, p, 12.0, 0.35F, 8);
      DragonEffects.screenFx(level, c, (byte)1);
      level.playSound(null, p.x, p.y, p.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 2.0F, 1.2F);
      level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5F, 1.4F);
      level.playSound(null, p.x, p.y, p.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.5F, 1.6F);
      if (this.onImpact != null) {
         this.onImpact.run();
      }
   }

   private void clientParticles() {
      float radius = this.radius();
      Vec3 p = this.position();

      for (int i = 0; i < 2; i++) {
         double a = this.random.nextDouble() * Math.PI * 2.0;
         double x = p.x + Math.cos(a) * radius;
         double z = p.z + Math.sin(a) * radius;
         this.level().addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -45144), x, p.y + 0.1, z, 0.0, 0.0, 0.0);
         if (this.random.nextInt(3) == 0) {
            this.level().addParticle(ParticleTypes.END_ROD, x, p.y + 0.1, z, 0.0, 0.05 + this.random.nextDouble() * 0.1, 0.0);
         }
      }
   }

   private static void send(ServerLevel level, ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
      level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread * 0.4, spread, speed);
   }

   public boolean isPickable() {
      return false;
   }

   public boolean hurt(DamageSource source, float damage) {
      if (!(level() instanceof ServerLevel level)) return false;
      return false;
   }

   public boolean shouldBeSaved() {
      return false;
   }

   protected void addAdditionalSaveData(CompoundTag output) {
   }

   protected void readAdditionalSaveData(CompoundTag input) {
   }

   public boolean isOnFire() {
      return false;
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return distance < Mth.square(256.0);
   }
}
