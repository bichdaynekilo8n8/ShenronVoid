package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.animation.Animation.LoopType;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class ShriekerTotem extends Monster implements GeoEntity {
   public com.bich.shenron.world.fracture.AbyssalOutcome outcome;
   private static final RawAnimation RISE = RawAnimation.begin().thenPlayAndHold("rise");
   private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
   private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("death");
   private static final RawAnimation SHRIEK = RawAnimation.begin().then("shriek", LoopType.PLAY_ONCE);
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   private Warden owner;
   private Vec3 signal, locked;
   private long expires, cascadeUntil;
   private static final net.minecraft.network.syncher.EntityDataAccessor<Long> CHARGE =
         net.minecraft.network.syncher.SynchedEntityData.defineId(ShriekerTotem.class,net.minecraft.network.syncher.EntityDataSerializers.LONG);

   private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> ANCHOR =
         net.minecraft.network.syncher.SynchedEntityData.defineId(ShriekerTotem.class,net.minecraft.network.syncher.EntityDataSerializers.INT);

   public net.minecraft.world.entity.Entity visualOwner(Level level) { return level.getEntity(entityData.get(ANCHOR)); }

   @Override
   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(CHARGE,-1L);
      builder.define(ANCHOR, -1);
   }

   public long chargeTick() { return entityData.get(CHARGE); }

   public boolean linkedTo(Warden boss) { return owner == boss && isAlive() && !isRemoved(); }

   public void reserveCascade(long end) {
      cascadeUntil = end;
      locked = null;
      shriekAt = Integer.MIN_VALUE;
   }

   public void cascadeCharge() {
      entityData.set(CHARGE,level().getGameTime());
      triggerAnim("shriek", "shriek");
      playSound(WRSounds.BOSS_SONIC_CHARGE.get(),2,1.15F);
   }
   private int life;

   public void listen(Vec3 signal) {
      this.signal = signal;
      expires = level().getGameTime() + 30;
   }
   private int shriekAt = Integer.MIN_VALUE;
   private float damage = 10.0F;

   public ShriekerTotem(EntityType<? extends Monster> type, Level level) {
      super(type, level);
      this.setNoAi(true);
      this.xpReward = 2;
   }

   public static Builder createAttributes() {
      return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 18.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.MOVEMENT_SPEED, 0.0);
   }

   public void setup(Warden owner, float damage, int offset) {
      this.owner = owner;
      entityData.set(ANCHOR, owner.getId());
      this.damage = damage;
      this.life = -offset;
   }

   public void tick() {
      super.tick();
      if (!this.level().isClientSide && !this.isDeadOrDying()) {
         this.life++;
         if (this.owner != null && this.owner.isAlive() && this.life <= 600
               && (life % 20 != 0 || com.bich.shenron.world.fracture.GuardiansOfReality.ownsAbyssalChild(this))) {
            if (level().getGameTime() < cascadeUntil) return;
            if (this.life > 20 && this.life % 70 == 0) {
               locked = null;
               if (signal != null && expires >= level().getGameTime() && distanceToSqr(signal) <= 484) {
                  locked = signal;
                  entityData.set(CHARGE,level().getGameTime());
                  this.triggerAnim("shriek", "shriek");
                  this.playSound(WRSounds.BOSS_SONIC_CHARGE.get(), 2.0F, 1.5F);
                  this.shriekAt = this.life + 6;
               }
            }

            if (this.life == this.shriekAt) {
               if (locked != null) {
                  Vec3 core = this.position().add(0.0, 1.4, 0.0);
                  Vec3 dir = locked.subtract(core).normalize();
                  com.bich.shenron.world.fracture.GuardiansOfReality.spawnAbyssalChild(this, new SonicWave(this.level(), this.owner, core.add(dir), dir, this.damage));
                  this.playSound(WRSounds.BOSS_SONIC_BOOM.get(), 2.0F, 1.6F);
               }
            }
         } else {
            this.kill();
         }
      }
   }

   public boolean hurt(DamageSource source, float amount) {
      return !(source.getEntity() instanceof Warden) && !(source.getEntity() instanceof SculkSpawn) ? super.hurt(source, amount) : false;
   }

   public void die(DamageSource source) {
      super.die(source);
      if (!this.level().isClientSide) {
         com.bich.shenron.world.fracture.GuardiansOfReality.spawnAbyssalChild(this, new EchoPulse(this.level(), this.position(), 3.0F, 10));
      }
   }

   protected boolean shouldDropLoot() {
      return false;
   }

   public boolean isPushable() {
      return false;
   }

   public boolean shouldBeSaved() {
      return false;
   }

   protected SoundEvent getHurtSound(DamageSource source) {
      return WRSounds.SPAWN_HURT.get();
   }

   protected SoundEvent getDeathSound() {
      return WRSounds.SPAWN_DEATH.get();
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(
         new AnimationController<>(
               this, "main", 2, state -> this.isDeadOrDying() ? state.setAndContinue(DEATH) : state.setAndContinue(this.tickCount < 20 ? RISE : IDLE)
            )
      );
      controllers.add(new AnimationController<>(this, "shriek", 0, state -> PlayState.STOP).triggerableAnim("shriek", SHRIEK));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }
}
