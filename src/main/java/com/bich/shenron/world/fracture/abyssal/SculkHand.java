package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import com.bich.shenron.world.fracture.AbyssalTerrain;
import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;

public class SculkHand extends FxEntity {
   private static final EntityDataAccessor<Integer> VISUAL_ANCHOR =
         SynchedEntityData.defineId(SculkHand.class, EntityDataSerializers.INT);

   @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(VISUAL_ANCHOR, -1);
   }

   public int visualGripId() { return entityData.get(VISUAL_ANCHOR); }

   private static final RawAnimation RISE_HOLD = RawAnimation.begin().thenPlay("rise").thenLoop("hold");
   private LivingEntity grabbed;
   private float damage = 3.0F;

   public SculkHand(EntityType<? extends SculkHand> type, Level level) {
      super(type, level, "hold");
      this.setLifetime(18);
   }

   public SculkHand(Level level, Vec3 pos, float damage) {
      this(WREntities.SCULK_HAND.get(), level);
      this.damage = damage;
      this.setPos(pos.x, pos.y, pos.z);
      this.setScale(1.3F, 1.3F);
   }

   private int delay, brace;

   public SculkHand warn(int ticks) {
      delay = ticks;
      setLifetime(getLifetime() + ticks);
      return this;
   }

   @Override
   protected void serverTick() {
      int activeAge = age - delay;
      if (activeAge < 1) return;
      if (activeAge == 1) {
         this.playSound(WRSounds.BOSS_SPIKES.get(), 1.5F, 0.7F);
         if (outcome == null && GuardiansOfReality.ownsAbyssalChild(this)) return;
         var box = new AABB(position(), position()).inflate(1.4, 2, 1.4);
         for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box, this::canAffect)) {
            if (!AbyssalTerrain.fits(e, position().add(0, .6, 0))
                  || !AbyssalTerrain.clear(e, e.getEyePosition(), position().add(0, 1, 0))) continue;
            // All hands in the cast share a lease table, including simultaneous grabs.
            if (outcome != null && !outcome.grab(e, 46)) continue;
            grabbed = e;
            entityData.set(VISUAL_ANCHOR, e.getId());
            setLifetime(52 + delay);
            impactWisps(e.getBoundingBox().getCenter(),6);
            applyHit(e, damage * 2);
            break;
         }
      }

      if (this.grabbed != null) {
         if (this.grabbed.level() != this.level() || !this.grabbed.isAlive() || this.grabbed.isRemoved() || activeAge > 46
               || !canAffect(grabbed) || grabbed.distanceToSqr(position()) > 12
               || !AbyssalTerrain.fits(grabbed, position().add(0, .6, 0))) {
            releaseGrip();
            return;
         }

         // Crouching through five sustained ticks breaks the grip after its initial impact.
         brace = activeAge > 8 && grabbed.isSteppingCarefully() ? brace + 1 : 0;
         if (brace >= 5) { releaseGrip(); return; }
         this.grabbed.teleportTo(this.getX(), this.getY() + 0.6, this.getZ());
         this.grabbed.setDeltaMovement(Vec3.ZERO);
         this.grabbed.hurtMarked = true;
         if (activeAge % 10 == 0) {
            applyHit(grabbed, damage);
         }
      }
   }

   private void releaseGrip() {
      if (grabbed != null && outcome != null) outcome.release(grabbed);
      grabbed = null;
      if (!level().isClientSide) entityData.set(VISUAL_ANCHOR, -1);
   }

   @Override
   public boolean isPickable() { return !isRemoved(); }

   @Override
   public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
      if (level().isClientSide || !(source.getEntity() instanceof net.minecraft.world.entity.player.Player)
            || amount < 3 || grabbed == null) return false;
      releaseGrip();
      discard();
      return true;
   }

   @Override
   public void onRemovedFromLevel() {
      releaseGrip();
      super.onRemovedFromLevel();
   }

   private void applyHit(LivingEntity target, float amount) {
      damageVictim(target, amount, null);
   }

   @Override
   protected float fadeStart() {
      return 0.9F;
   }

   @Override
   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, "loop", 0, state -> state.setAndContinue(RISE_HOLD)));
   }
}
