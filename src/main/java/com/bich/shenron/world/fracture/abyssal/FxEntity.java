package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.util.GeckoLibUtil;

public abstract class FxEntity extends Entity implements GeoEntity {
   public com.bich.shenron.world.fracture.AbyssalOutcome outcome;
   private static final EntityDataAccessor<Float> DATA_SCALE_XZ = SynchedEntityData.defineId(FxEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Float> DATA_SCALE_Y = SynchedEntityData.defineId(FxEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Float> DATA_PITCH = SynchedEntityData.defineId(FxEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(FxEntity.class, EntityDataSerializers.LONG);
   private static final EntityDataAccessor<Integer> DATA_LIFE = SynchedEntityData.defineId(FxEntity.class, EntityDataSerializers.INT);
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   private final RawAnimation loop;
   protected int age;

   protected FxEntity(EntityType<?> type, Level level, String loopAnim) {
      super(type, level);
      this.noPhysics = true;
      if (!level.isClientSide) entityData.set(START, level.getGameTime());
      this.loop = RawAnimation.begin().thenLoop(loopAnim);
   }

   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
      builder.define(DATA_SCALE_XZ, 1.0F);
      builder.define(DATA_SCALE_Y, 1.0F);
      builder.define(DATA_PITCH, 0.0F);
      builder.define(DATA_LIFE, 20);
      builder.define(START, -1L);
   }

   public int getLifetime() {
      return (Integer)this.entityData.get(DATA_LIFE);
   }

   protected void setLifetime(int ticks) {
      this.entityData.set(DATA_LIFE, ticks);
   }

   public float getAlpha(float partialTick) {
      long startTick = entityData.get(START);
      float a = Math.max(0, startTick < 0 ? age : level().getGameTime() - startTick) + partialTick;
      int life = Math.max(1, this.getLifetime());
      float in = Math.min(1.0F, a / 2.0F);
      float start = life * this.fadeStart();
      float out = a < start ? 1.0F : Math.max(0.0F, 1.0F - (a - start) / Math.max(1.0F, life - start));
      return in * out;
   }

   protected float fadeStart() {
      return 0.55F;
   }

   public float getScaleXZ() {
      return (Float)this.entityData.get(DATA_SCALE_XZ);
   }

   public float getScaleY() {
      return (Float)this.entityData.get(DATA_SCALE_Y);
   }

   public float getFxPitch() {
      return (Float)this.entityData.get(DATA_PITCH);
   }

   protected void setScale(float xz, float y) {
      this.entityData.set(DATA_SCALE_XZ, xz);
      this.entityData.set(DATA_SCALE_Y, y);
   }

   protected void setFxPitch(float pitch) {
      this.entityData.set(DATA_PITCH, pitch);
   }

   public void tick() {
      super.tick();
      this.age++;
      if (!this.level().isClientSide) {
         this.serverTick();

         if (this.age >= this.getLifetime()) {
            this.discard();
         }
      }
   }

   protected abstract void serverTick();

   protected final boolean canAffect(LivingEntity target) {
      return hittable(target) && !target.isRemoved() && (outcome == null || !outcome.protectedTarget(target))
            && com.bich.shenron.world.fracture.GuardiansOfReality.permitsAbyssalTarget(this, target);
   }

   protected final boolean damageVictim(LivingEntity victim, float amount, net.minecraft.world.damagesource.DamageSource source) {
      if (outcome != null) amount = outcome.permitted(victim, amount);
      if (amount <= 0) return false;
      float before = victim.getHealth();
      boolean hit = source == null ? com.bich.shenron.world.fracture.DomainCombat.magic(this, victim, amount)
            : victim.hurt(source, amount);
      if (hit && outcome != null) {
         outcome.damageAccepted(victim, amount);
         outcome.applied(victim, before);
      }
      return hit;
   }

   protected final void impactWisps(net.minecraft.world.phys.Vec3 point, int count) {
      if (level() instanceof net.minecraft.server.level.ServerLevel server)
         server.sendParticles(WRParticles.SOUL_WISP.get(),point.x,point.y,point.z,Math.min(count,7),
               .2,.16,.2,.075);
   }

   protected final void pushVictim(LivingEntity target, double x, double y, double z) {
      var before = target.getDeltaMovement();
      target.push(x, y, z);
      target.hurtMarked = true;
      if (outcome != null) outcome.displaced(target, target.getDeltaMovement().distanceTo(before));
   }

   protected static boolean hittable(LivingEntity e) {
      return e.isAlive() && !(e instanceof Warden) && !(e instanceof SculkSpawn) && !(e instanceof ShriekerTotem) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, "loop", 0, state -> state.setAndContinue(this.loop)));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }

   public boolean shouldBeSaved() {
      return false;
   }

   public boolean isPickable() {
      return false;
   }

   public boolean isPushable() {
      return false;
   }

   public boolean hurt(DamageSource source, float amount) {
      return false;
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
   }

   @Override
   public AABB getBoundingBoxForCulling() {
      return getBoundingBox().inflate(Math.max(1, getScaleXZ()), Math.max(1, getScaleY()), Math.max(1, getScaleXZ()));
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return distance < 9216.0;
   }
}
