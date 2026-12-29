package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class SculkSpike extends Entity {
   public com.bich.shenron.world.fracture.AbyssalOutcome outcome;
   private int warmup;
   private boolean sentSpikeEvent;
   private int lifeTicks = 22;
   private static final EntityDataAccessor<Integer> HOLD = SynchedEntityData.defineId(SculkSpike.class,EntityDataSerializers.INT);

   public SculkSpike linger(int ticks) {
      entityData.set(HOLD,Math.clamp(ticks,0,80));
      lifeTicks = 22 + entityData.get(HOLD);
      return this;
   }
   private LivingEntity owner;
   private float damage = 10.0F;
   private final Set<Integer> damaged = new HashSet<>();
   private static final EntityDataAccessor<Long> ERUPTION = SynchedEntityData.defineId(SculkSpike.class, EntityDataSerializers.LONG);

   public SculkSpike(EntityType<? extends SculkSpike> type, Level level) {
      super(type, level);
   }

   public SculkSpike(Level level, double x, double y, double z, int warmup, LivingEntity owner, float damage) {
      this(WREntities.SCULK_SPIKE.get(), level);
      this.warmup = warmup;
      this.owner = owner;
      this.damage = damage;
      this.setPos(x, y, z);
      this.setYRot(this.random.nextFloat() * 360.0F);
   }

   protected void defineSynchedData(SynchedEntityData.Builder builder) {
      builder.define(ERUPTION, -1L);
      builder.define(HOLD,0);
   }

   public void tick() {
      super.tick();
      if (level().isClientSide) return;
      if (outcome == null && com.bich.shenron.world.fracture.GuardiansOfReality.taggedAbyssalChild(this)) {
         discard();
      } else if (this.warmup > 0) {
         this.warmup--;
      } else {
         if (!this.sentSpikeEvent) {
            this.sentSpikeEvent = true;
            entityData.set(ERUPTION, level().getGameTime());
            this.playSound(WRSounds.BOSS_SPIKES.get(), .68F, 1.15F + this.random.nextFloat() * .23F);
            if (level() instanceof net.minecraft.server.level.ServerLevel server && (getId() & 1) == 0)
               server.sendParticles(com.bich.shenron.registry.ModParticles.ABYSS_SHARD.get(),
                     getX(),getY()+.25,getZ(),3,.28,.12,.28,.08);
         }

         int emergeTick = 22 + entityData.get(HOLD) - this.lifeTicks;
         if (emergeTick <= 10) {
            for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.25, 0.6, 0.25))) {
               this.dealDamageTo(e);
            }
         }

         this.lifeTicks--;
         if (this.lifeTicks <= 0) {
            this.discard();
         }
      }
   }

   private void dealDamageTo(LivingEntity target) {
      if (target == owner || !target.isAlive() || target.isRemoved()
            || owner instanceof Warden && !FxEntity.hittable(target)
            || target instanceof Player p && (p.isSpectator() || p.isCreative())
            || !com.bich.shenron.world.fracture.GuardiansOfReality.permitsAbyssalTarget(this, target)
            || outcome != null && outcome.protectedTarget(target)
            || !damaged.add(target.getId())) return;
      DamageSource source = owner != null ? damageSources().mobAttack(owner) : damageSources().generic();
      float allowed = outcome == null ? damage : outcome.permitted(target, damage);
      if (allowed <= 0) return;
      float before = target.getHealth();
      if (target.hurt(source, allowed)) {
         if (outcome != null) {
            outcome.damageAccepted(target, allowed);
            outcome.applied(target, before);
         }
         target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1));
      }
   }

   public long eruptionTick() { return entityData.get(ERUPTION); }

   public float getAnimationProgress(float partialTicks) {
      long start = entityData.get(ERUPTION);
      if (start < 0) return 0;
      float elapsed = level().getGameTime() - start + partialTicks;
      if (elapsed < 5) return Mth.clamp(elapsed / 5, 0, 1);
      int hold = 14 + entityData.get(HOLD);
      return elapsed < hold ? 1 : Mth.clamp(1 - (elapsed - hold) / 8, 0, 1);
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.warmup = tag.getInt("Warmup");
      this.lifeTicks = tag.contains("LifeTicks") ? tag.getInt("LifeTicks") : 22;
      this.damage = tag.getFloat("SpikeDamage");
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
      tag.putInt("Warmup", this.warmup);
      tag.putInt("LifeTicks", this.lifeTicks);
      tag.putFloat("SpikeDamage", this.damage);
   }

   public int remainingTicks() { return warmup + lifeTicks; }

   @Override
   public boolean shouldBeSaved() { return !com.bich.shenron.world.fracture.GuardiansOfReality.taggedAbyssalChild(this); }

   public boolean isPickable() {
      return false;
   }

   public boolean isPushable() {
      return false;
   }

   public boolean hurt(DamageSource source, float amount) {
      return false;
   }
}
