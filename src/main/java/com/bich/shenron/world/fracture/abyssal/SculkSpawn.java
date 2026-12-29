package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;
import com.bich.shenron.world.fracture.AbyssalTerrain;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.animation.Animation.LoopType;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class SculkSpawn extends Monster implements GeoEntity {
   private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
   private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
   private static final RawAnimation EMERGE = RawAnimation.begin().thenPlayAndHold("emerge");
   private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("death");
   private static final RawAnimation LUNGE = RawAnimation.begin().then("lunge", LoopType.PLAY_ONCE);
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   private UUID ownerUUID;
   public enum Role { HUNTER, FLANKER, BLOCKER, GUARDIAN }
   private Role role = Role.HUNTER;
   private UUID assigned;
   private net.minecraft.world.phys.Vec3 destination;
   private long orderUntil, nextStrike, nextPath;

   public void order(Role role, UUID target, net.minecraft.world.phys.Vec3 goal, long now) {
      this.role = role;
      assigned = target;
      destination = goal;
      orderUntil = now + 32;
   }

   public SculkSpawn(EntityType<? extends Monster> type, Level level) {
      super(type, level);
      this.xpReward = 5;
   }

   public static Builder createAttributes() {
      return Monster.createMonsterAttributes()
         .add(Attributes.MAX_HEALTH, 26.0)
         .add(Attributes.MOVEMENT_SPEED, 0.3)
         .add(Attributes.ATTACK_DAMAGE, 5.0)
         .add(Attributes.FOLLOW_RANGE, 32.0);
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(0, new FloatGoal(this));
      this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, "main", 3, state -> {
         if (this.isDeadOrDying()) {
            return state.setAndContinue(DEATH);
         } else {
            return this.tickCount < 20 ? state.setAndContinue(EMERGE) : state.setAndContinue(state.isMoving() ? WALK : IDLE);
         }
      }));
      controllers.add(new AnimationController<>(this, "attack", 0, state -> PlayState.STOP).triggerableAnim("lunge", LUNGE));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }

   public boolean doHurtTarget(Entity target) {
      if (!(target instanceof Player p) || p.isCreative() || p.isSpectator() || !p.isAlive()
            || !com.bich.shenron.world.fracture.GuardiansOfReality.permitsAbyssalTarget(this, p)) return false;
      boolean hit = super.doHurtTarget(target);
      this.triggerAnim("attack", "lunge");
      return hit;
   }

   public void setOwner(Warden owner) {
      this.ownerUUID = owner.getUUID();
   }

   public void tick() {
      super.tick();
      if (!(level() instanceof ServerLevel server) || isDeadOrDying() || ownerUUID == null) return;
      if (tickCount >= WRConfig.spawnLifetime.get() || tickCount % 20 == 0
            && !com.bich.shenron.world.fracture.GuardiansOfReality.ownsAbyssalChild(this)) {
         server.sendParticles(WRParticles.SOUL_WISP.get(), getX(), getY() + .4, getZ(), 10, .3, .3, .3, .05);
         discard();
         return;
      }
      long now = server.getGameTime();
      if (destination == null || now > orderUntil) { getNavigation().stop(); return; }
      if (assigned != null && server.getEntity(assigned) instanceof Player p && p.isAlive() && !p.isRemoved()
            && !p.isCreative() && !p.isSpectator() && distanceToSqr(p) < 9 && isWithinMeleeAttackRange(p)
            && now >= nextStrike && hasLineOfSight(p)) {
         getLookControl().setLookAt(p);
         nextStrike = now + 20;
         doHurtTarget(p);
      }
      if (distanceToSqr(destination) <= 1) {
         getNavigation().stop();
         return;
      }
      if (now < nextPath || (tickCount + getId()) % 5 != 0) return;
      nextPath = now + 15;
      if (!AbyssalTerrain.routeLoaded(this, 12)) {
         getNavigation().stop();
         return;
      }
      var step = destination.subtract(position());
      var next = step.lengthSqr() > 100 ? position().add(step.normalize().scale(10)) : destination;
      var floor = AbyssalTerrain.floor(level(), next, 2, 3);
      if (floor == null || !AbyssalTerrain.fits(this, floor)) {
         getNavigation().stop();
         return;
      }
      var path = getNavigation().createPath(BlockPos.containing(floor), 0, 12);
      if (!AbyssalTerrain.walkable(this, path) || !getNavigation().moveTo(path, role == Role.GUARDIAN ? 1 : 1.25))
         getNavigation().stop();
   }

   public void die(DamageSource source) {
      super.die(source);
      if (!this.level().isClientSide) {
         com.bich.shenron.world.fracture.GuardiansOfReality.spawnAbyssalChild(this, new Shockwave(this.level(), null, this.position(), 2.5F, 6, 4.0F));
      }
   }

   public void addAdditionalSaveData(CompoundTag tag) {
      super.addAdditionalSaveData(tag);
      if (this.ownerUUID != null) {
         tag.putUUID("Owner", this.ownerUUID);
      }
   }

   public void readAdditionalSaveData(CompoundTag tag) {
      super.readAdditionalSaveData(tag);
      if (tag.hasUUID("Owner")) {
         this.ownerUUID = tag.getUUID("Owner");
      }
   }

   protected SoundEvent getAmbientSound() {
      return WRSounds.SPAWN_AMBIENT.get();
   }

   protected SoundEvent getHurtSound(DamageSource source) {
      return WRSounds.SPAWN_HURT.get();
   }

   protected SoundEvent getDeathSound() {
      return WRSounds.SPAWN_DEATH.get();
   }

   protected void playStepSound(BlockPos pos, BlockState state) {
      this.playSound(SoundEvents.SCULK_BLOCK_STEP, 0.4F, 1.4F);
   }
}
