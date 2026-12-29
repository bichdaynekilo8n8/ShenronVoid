package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class LeapMarker extends FxEntity {
   private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> GAPS =
         net.minecraft.network.syncher.SynchedEntityData.defineId(LeapMarker.class,
               net.minecraft.network.syncher.EntityDataSerializers.INT);

   @Override
   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(GAPS,0);
   }

   public LeapMarker enclosure(int gaps) {
      entityData.set(GAPS,gaps);
      return this;
   }

   public int gaps() { return entityData.get(GAPS); }
   private float radius = 4.0F;

   public LeapMarker(EntityType<? extends LeapMarker> type, Level level) {
      super(type, level, "spin");
   }

   public LeapMarker(Level level, Vec3 pos, float radius, int life) {
      this(WREntities.LEAP_MARKER.get(), level);
      this.radius = radius;
      this.setLifetime(life);
      this.setPos(pos.x, pos.y + 0.02, pos.z);
      this.setScale(radius, 1.0F);
   }

   @Override
   protected void serverTick() {
      float k = (float)this.age / this.getLifetime();
      this.setScale(this.radius * (1.15F - 0.15F * k), 1.0F);
   }

   @Override
   protected float fadeStart() {
      return 0.85F;
   }
}
