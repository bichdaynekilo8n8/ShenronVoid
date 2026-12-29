package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class Shockwave extends FxEntity {
   private float radius = 8.0F;
   private int growTicks = 16;
   private float damage;
   private final Set<Integer> hit = new HashSet<>();

   public Shockwave(EntityType<? extends Shockwave> type, Level level) {
      super(type, level, "crack");
   }

   public Shockwave(Level level, Warden owner, Vec3 pos, float radius, int growTicks, float damage) {
      this(WREntities.SHOCKWAVE.get(), level);
      this.radius = radius;
      this.growTicks = growTicks;
      this.damage = damage;
      this.setLifetime(growTicks + 6);
      this.setPos(pos.x, pos.y, pos.z);
      this.setScale(0.2F, 1.0F);
   }

   public void exclude(LivingEntity target) { hit.add(target.getId()); }

   @Override
   protected void serverTick() {
      float r = this.radius * Math.min(1.0F, (float)this.age / this.growTicks);
      float sink = this.age > this.growTicks ? 1.0F - (this.age - this.growTicks) / 6.0F : 1.0F;
      this.setScale(Math.max(0.2F, r), Math.max(0.05F, sink));
      if (this.age <= this.growTicks) {
         double reach = r + 1.5;

         for (LivingEntity e : this.level()
            .getEntitiesOfClass(LivingEntity.class, new AABB(this.position(), this.position()).inflate(reach, 2.0, reach), this::canAffect)) {
            if (!this.hit.contains(e.getId()) && e.onGround()) {
               double d = Math.sqrt(Math.pow(e.getX() - this.getX(), 2.0) + Math.pow(e.getZ() - this.getZ(), 2.0));
               if (d >= r - 1.1 && d <= r + 1.1 &&
                     (outcome == null || com.bich.shenron.world.fracture.AbyssalTerrain.surface(this, position(), e.position()) != null)) {
                  this.hit.add(e.getId());
                  if (damageVictim(e, damage, null)) {
                     pushVictim(e, 0, .7, 0);
                  }
               }
            }
         }
      }
   }
}
