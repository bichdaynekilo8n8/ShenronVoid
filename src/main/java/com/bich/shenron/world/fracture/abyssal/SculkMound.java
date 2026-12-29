package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class SculkMound extends FxEntity {
   public SculkMound(EntityType<? extends SculkMound> type, Level level) {
      super(type, level, "churn");
      this.setLifetime(140);
   }

   public SculkMound(Level level, Vec3 pos) {
      this(WREntities.SCULK_MOUND.get(), level);
      this.setPos(pos.x, pos.y, pos.z);
      this.setScale(1.4F, 1.0F);
   }

   @Override
   protected void serverTick() {
      if (this.age % 4 == 0 && this.level() instanceof ServerLevel server) {
         server.sendParticles(
            com.bich.shenron.registry.ModParticles.ABYSS_SHARD.get(),
            this.getX(),
            this.getY() + 0.3,
            this.getZ(),
            4,
            0.6,
            0.1,
            0.6,
            0.2
         );
      }
   }
}
