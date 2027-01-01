package com.bich.shenron.reborn.entity;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.world.Zipline;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class ZiplineHandle extends Entity {
   private static final int SLOW_FALL = 200;
   private Zipline.@Nullable Plan plan;
   private @Nullable EndCrystal crystal;
   private double s;
   private int dir;
   private boolean arrived;

   public ZiplineHandle(EntityType<? extends ZiplineHandle> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public ZiplineHandle(ServerLevel level, Zipline.Plan plan, int from, EndCrystal crystal) {
      this((EntityType<? extends ZiplineHandle>)BEDEntities.ZIPLINE_HANDLE.get(), level);
      this.plan = plan;
      this.crystal = crystal;
      this.dir = from;
      this.s = from > 0 ? 0.0 : plan.route().total();
      this.setPos(plan.route().at(this.s));
   }

   protected void defineSynchedData(Builder entityData) {
   }

   public void tick() {
      super.tick();
      if (this.level() instanceof ServerLevel level) {
         Entity rider = this.getFirstPassenger();
         if (rider == null) {
            this.discard();
         } else {
            Zipline.Plan p = this.plan;
            EndCrystal c = this.crystal;
            if (p != null && c != null && c.isAlive() && Zipline.enabled(level)) {
               double total = p.route().total();
               double next = Mth.clamp(this.s + this.dir * 0.6 * Math.min(1.0, (this.tickCount + 1) / 10.0), 0.0, total);
               Vec3 point = p.route().at(next);
               if (!passable(level, rider, rider.getBoundingBox().expandTowards(point.subtract(position())))) {
                  this.ejectPassengers();
                  this.discard();
                  return;
               }
               this.s = next;
               this.setPos(point);
               level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 0.1, this.getZ(), 2, 0.1, 0.05, 0.1, 0.05);
               if (this.tickCount % 4 == 0) {
                  level.playSound(
                     null, this.getX(), this.getY(), this.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.35F, 1.3F + this.random.nextFloat() * 0.3F
                  );
               }

               if (this.dir > 0 ? this.s >= total : this.s <= 0.0) {
                  Vec3 stand = this.dir > 0 ? p.altarStand() : p.towerStand();
                  this.arrived = passable(level, rider, rider.getBoundingBox().move(stand.subtract(rider.position())));
                  rider.stopRiding();
                  if (this.arrived) rider.dismountTo(stand.x, stand.y, stand.z);
                  rider.resetFallDistance();
                  level.playSound(null, stand.x, stand.y, stand.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 1.0F);
                  this.discard();
               }
            } else {
               level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
               this.ejectPassengers();
               this.discard();
            }
         }
      }
   }

   private static boolean passable(ServerLevel level, Entity rider, net.minecraft.world.phys.AABB box) {
      return ChunkAvailability.hasChunks(level, net.minecraft.core.BlockPos.containing(box.minX, box.minY, box.minZ),
            net.minecraft.core.BlockPos.containing(box.maxX, box.maxY, box.maxZ))
            && level.getWorldBorder().isWithinBounds(box) && level.noBlockCollision(rider, box);
   }

   protected void removePassenger(Entity passenger) {
      super.removePassenger(passenger);
      if (!this.arrived && !this.level().isClientSide() && passenger instanceof LivingEntity living) {
         living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false, true));
         living.resetFallDistance();
      }
   }

   public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
      return passenger.position();
   }

   public boolean shouldRiderSit() {
      return false;
   }

   public boolean isPickable() {
      return false;
   }

   public boolean hurt(DamageSource source, float damage) {
      if (!(level() instanceof ServerLevel level)) return false;
      return false;
   }

   protected void addAdditionalSaveData(CompoundTag output) {
   }

   protected void readAdditionalSaveData(CompoundTag input) {
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return false;
   }
}
