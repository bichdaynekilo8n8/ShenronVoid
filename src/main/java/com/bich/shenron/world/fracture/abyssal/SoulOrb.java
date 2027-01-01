package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.monster.warden.Warden;

import net.minecraft.util.Mth;
import com.bich.shenron.world.fracture.AbyssalTerrain;
import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public class SoulOrb extends FxEntity {
   private static final EntityDataAccessor<Integer> VISUAL_ANCHOR =
         SynchedEntityData.defineId(SoulOrb.class, EntityDataSerializers.INT);

   private static final EntityDataAccessor<Boolean> VISUAL_LAUNCH =
         SynchedEntityData.defineId(SoulOrb.class, EntityDataSerializers.BOOLEAN);

   @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(VISUAL_ANCHOR, -1);
      builder.define(VISUAL_LAUNCH, false);
   }

   public int visualOwnerId() { return entityData.get(VISUAL_ANCHOR); }

   private static final double SPEED = 0.7;
   private Warden owner;
   private int index;
   private int count = 1;
   private LivingEntity target;
   private int launchedAt = -1;
   private Vec3 velocity = Vec3.ZERO;
   private float damage;

   public SoulOrb(EntityType<? extends SoulOrb> type, Level level) {
      super(type, level, "flicker");
      this.setLifetime(200);
   }

   public SoulOrb(Level level, Warden owner, int index, int count, float damage) {
      this(WREntities.SOUL_ORB.get(), level);
      this.owner = owner;
      entityData.set(VISUAL_ANCHOR, owner.getId());
      this.index = index;
      this.count = count;
      this.damage = damage;
      Vec3 c = owner.position().add(0, 2.2, 0);
      this.setPos(c.x, c.y, c.z);
      this.setScale(2.2F, 2.2F);
   }

   public boolean isLaunched() {
      return level().isClientSide ? entityData.get(VISUAL_LAUNCH) : this.launchedAt >= 0;
   }

   private Vec3 signal(LivingEntity victim) {
      if (outcome == null && !GuardiansOfReality.ownsAbyssalChild(this)) return victim.getEyePosition();
      var feet = GuardiansOfReality.abyssalSignal(this, victim);
      return feet == null ? null : feet.add(0, 1.45, 0);
   }

   public void launch(LivingEntity target) {
      Vec3 aim = signal(target);
      if (aim != null) launch(target, aim);
   }

   public void launch(LivingEntity target, Vec3 aim) {
      this.target = target;
      this.launchedAt = this.age;
      entityData.set(VISUAL_LAUNCH, true);
      this.velocity = aim.subtract(this.position()).normalize().scale(SPEED);
      this.playSound(WRSounds.BOSS_SONIC_CHARGE.get(), 1.0F, 1.8F);
   }

   @Override
   protected void serverTick() {

      if (owner == null || !owner.isAlive() || owner.level() != level()) { discard(); return; }
      if (!this.isLaunched()) {
         if (this.owner != null && this.owner.isAlive()) {
            double r = Math.min(1.0, this.age / 12.0) * 3.4;
            double a = this.age * 0.22 + (Math.PI * 2) * this.index / this.count;
            Vec3 c = this.owner.position().add(0, 2.2, 0);
            double tilt = Math.sin(a + this.age * 0.05) * 1.1;
            Vec3 next = c.add(Math.cos(a) * r, .4 + tilt + Math.sin(age * .3 + index) * .25, Math.sin(a) * r);
            if (AbyssalTerrain.loaded(level(), new AABB(next, next))) setPos(next);
            this.setYRot((float)Math.toDegrees(a));
         } else {
            this.discard();
         }
      } else {
         int flown = this.age - this.launchedAt;
         if (flown < 15 && target != null && target.level() == level() && canAffect(target)) {
            // Without fresh evidence the orb continues on its previous ballistic heading.
            Vec3 aim = signal(target);
            if (aim != null && position().distanceToSqr(aim) <= 36 * 36 && AbyssalTerrain.clear(this, position(), aim)) {
               Vec3 want = aim.subtract(position()).normalize().scale(SPEED);
               velocity = velocity.lerp(want, .12).normalize().scale(SPEED);
            }
         } else target = null;

         Vec3 from = this.position();
         Vec3 to = from.add(this.velocity);
         if (!AbyssalTerrain.loaded(level(), new AABB(from,to))) { discard(); return; }
         this.setYRot((float)(Mth.atan2(this.velocity.z, this.velocity.x) * 180.0F / (float)Math.PI) - 90.0F);
         HitResult wall = level().clip(new ClipContext(from, to, Block.COLLIDER, Fluid.NONE, this));
         Vec3 end = wall.getType() == Type.MISS ? to : wall.getLocation();
         LivingEntity victim = null;
         double nearest = from.distanceToSqr(end);
         for (var candidate : level().getEntitiesOfClass(LivingEntity.class,new AABB(from,end).inflate(.6),this::canAffect)) {
            var contact = candidate.getBoundingBox().inflate(.2).clip(from,end);
            if (candidate.getBoundingBox().contains(from)) contact = java.util.Optional.of(from);
            if (contact.isEmpty() || from.distanceToSqr(contact.get()) > nearest
                  || !AbyssalTerrain.clear(this,from,candidate.getBoundingBox().getCenter())) continue;
            nearest = from.distanceToSqr(contact.get());
            victim = candidate;
         }
         if (victim != null) burst(victim);
         else if (wall.getType() == Type.MISS && flown <= 60) setPos(to.x,to.y,to.z);
         else burst(null);
      }
   }

   private void burst(LivingEntity hit) {
      impactWisps(hit == null ? position() : hit.getBoundingBox().getCenter(),hit == null ? 3 : 7);
      if (hit != null && damageVictim(hit, damage, damageSources().indirectMagic(this, owner))) {
         hit.addEffect(new MobEffectInstance(WREffects.SCULK_DAZE, 50, 0));
      }

      com.bich.shenron.world.fracture.GuardiansOfReality.spawnAbyssalChild(this, new EchoPulse(this.level(), this.position().add(0.0, -0.4, 0.0), 2.5F, 8));
      this.playSound(WRSounds.BOSS_SONIC_BOOM.get(), 1.0F, 1.7F);
      this.discard();
   }
}
