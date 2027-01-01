package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import com.bich.shenron.world.fracture.GuardianImpact;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public class SonicWave extends FxEntity {
   private static final double SPEED = 1.1;
   private Warden owner;
   private Vec3 dir = new Vec3(0.0, 0.0, 1.0);
   private float damage;
   private int insideBlock;
   private boolean blade;

   public boolean bladeShape() { return Math.abs(getScaleXZ() - getScaleY()) > .75F; }

   public SonicWave blade() {
      blade = true;
      setLifetime(7);
      setScale(1.55F,.46F);
      return this;
   }
   private final Set<Integer> hit = new HashSet<>();

   public SonicWave(EntityType<? extends SonicWave> type, Level level) {
      super(type, level, "fly");
      this.setLifetime(24);
   }

   public SonicWave(Level level, Warden owner, Vec3 pos, Vec3 dir, float damage) {
      this(WREntities.SONIC_WAVE.get(), level);
      this.owner = owner;
      this.dir = dir.normalize();
      this.damage = damage;
      this.setPos(pos.x, pos.y, pos.z);
      double horiz = Math.sqrt(this.dir.x * this.dir.x + this.dir.z * this.dir.z);
      this.setYRot((float)(Mth.atan2(this.dir.z, this.dir.x) * 180.0F / (float)Math.PI) - 90.0F);
      this.setFxPitch((float)(-(Mth.atan2(this.dir.y, horiz) * 180.0F / (float)Math.PI)));
      this.setScale(0.35F, 0.35F);
   }

   private void resonance(Vec3 at) {
      if (level() instanceof ServerLevel level)
         GuardianImpact.send(level, owner == null ? this : owner, 0, GuardianImpact.Cue.SCULK_SONIC, at, dir);
   }

   @Override
   protected void serverTick() {
      Vec3 from = this.position();
      Vec3 to = from.add(this.dir.scale(1.1));
      if (!com.bich.shenron.world.fracture.AbyssalTerrain.loaded(level(), new net.minecraft.world.phys.AABB(from,to))) {
         discard();
         return;
      }

      HitResult block = level().clip(new ClipContext(from,to,Block.COLLIDER,Fluid.NONE,this));
      if (block.getType() != Type.MISS && (blade || ++insideBlock > 3)) {
         resonance(block.getLocation());
         playSound(WRSounds.BOSS_ECHO.get(),.72F,blade ? 1.5F : 1.2F);
         discard();
         return;
      }
      for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().expandTowards(this.dir.scale(1.1)).inflate(1.2), this::canAffect)) {
         if (!this.hit.contains(e.getId()) && com.bich.shenron.world.fracture.AbyssalCombat.distanceToSegment(e.getBoundingBox().getCenter(), from, to) < (blade ? 1.4 : 1.6)
               && (!blade || com.bich.shenron.world.fracture.AbyssalTerrain.clear(this,from,e.getBoundingBox().getCenter()))) {
            this.hit.add(e.getId());
            if (damageVictim(e, damage, damageSources().sonicBoom(owner != null ? owner : this))) {
               resonance(e.getBoundingBox().getCenter());
               boolean barrage = outcome != null && outcome.is(com.bich.shenron.world.fracture.AbyssalCombat.BARRAGE);
               double push = barrage ? .32 : blade ? .6 : 1.5;
               Vec3 kb = dir.scale(push);
               pushVictim(e, kb.x, barrage ? .13 : .45, kb.z);
               if (outcome != null && outcome.is(com.bich.shenron.world.fracture.AbyssalCombat.ECHO))
                  e.addEffect(new net.minecraft.world.effect.MobEffectInstance(WREffects.SCULK_DAZE,100,0));
            }
         }
      }

      setPos(to.x,to.y,to.z);
      if (!blade) {
         float grow = .4F + age * .09F;
         setScale(grow,grow);
      }
   }
}
