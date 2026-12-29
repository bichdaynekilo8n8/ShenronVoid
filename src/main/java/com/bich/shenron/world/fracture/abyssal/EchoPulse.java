package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class EchoPulse extends FxEntity {
   private float radius = 16.0F;

   public EchoPulse(EntityType<? extends EchoPulse> type, Level level) {
      super(type, level, "pulse");
   }

   public EchoPulse(Level level, Vec3 pos, float radius, int life) {
      this(WREntities.ECHO_PULSE.get(), level);
      this.radius = radius;
      this.setLifetime(life);
      this.setPos(pos.x, pos.y, pos.z);
      this.setScale(0.3F, 1.0F);
   }

   @Override
   protected void serverTick() {
      float k = (float)this.age / this.getLifetime();
      float eased = 1.0F - (1.0F - k) * (1.0F - k);
      this.setScale(Math.max(0.3F, this.radius * eased), Math.max(0.1F, 1.6F * (1.0F - k)));
   }
}
