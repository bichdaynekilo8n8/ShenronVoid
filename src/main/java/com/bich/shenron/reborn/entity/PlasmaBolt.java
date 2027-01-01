package com.bich.shenron.reborn.entity;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.ServerData;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.DomainAwareness;
import com.bich.shenron.reborn.monster.DragonEffects;
import net.minecraft.core.particles.ParticleTypes;

import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

public class PlasmaBolt extends Projectile {
   private static final EntityDataAccessor<Boolean> DATA_BIG = SynchedEntityData.defineId(PlasmaBolt.class, EntityDataSerializers.BOOLEAN);
   private static final int LIFETIME = 120;
   public static final float BIG_SCALE = 1.5F;

   private Action cast=Action.PLASMA;
   private Vec3 destination;
   private float tacticalDamage=1;

   public Action castAction() { return cast; }

   public void tactical(Action action,float damage,Vec3 locked) {
      cast=action;
      tacticalDamage=damage;
      destination=locked;
   }

   public PlasmaBolt(EntityType<? extends PlasmaBolt> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public PlasmaBolt(Level level, EnderDragon owner, boolean big) {
      this((EntityType<? extends PlasmaBolt>)BEDEntities.PLASMA_BOLT.get(), level);
      this.setOwner(owner);
      this.entityData.set(DATA_BIG, big);
   }

   @Override protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
      super.addAdditionalSaveData(tag);
      tag.putBoolean("Big", isBig());
      tag.putInt("Age", tickCount);
   }

   @Override protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
      super.readAdditionalSaveData(tag);
      entityData.set(DATA_BIG, tag.getBoolean("Big"));
      tickCount = tag.getInt("Age");
   }

   @Override public boolean shouldBeSaved() {
      return destination==null && super.shouldBeSaved();
   }

   public boolean isBig() {
      return (Boolean)this.entityData.get(DATA_BIG);
   }

   public float scale() {
      return this.isBig() ? 1.5F : 1.0F;
   }

   protected void defineSynchedData(Builder entityData) {
      entityData.define(DATA_BIG, false);
   }

   protected double getDefaultGravity() {
      return 0.0;
   }

   public void tick() {
      super.tick();
      Vec3 movement = this.getDeltaMovement();
      if (!this.level().isClientSide()) {
         if (!(getOwner() instanceof EnderDragon dragon) || dragon.isRemoved() || dragon.isDeadOrDying()
               || dragon.level() != level() || !com.bich.shenron.reborn.BetterEnderDragon.active(dragon)
               || dragon.getPhaseManager().getCurrentPhase().getPhase() == net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.DYING
               || com.bich.shenron.reborn.monster.DragonPhase2.inTransition(dragon)
               || com.bich.shenron.reborn.monster.DragonPhase3.inTransition(dragon)
               || !DomainAwareness.loaded((ServerLevel)level(),position(),position().add(movement))) {
            discard();
            return;
         }
         if (destination!=null && position().distanceToSqr(destination)<=movement.lengthSqr()*1.12) {
            if (!DomainAwareness.visible(this, position(), destination)) {
               dissipate();
               return;
            }
            setPos(destination);
            explode(null);
            return;
         }
         HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
         if (hit.getType() != Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            this.hitTargetOrDeflectSelf(hit);
            if (this.isRemoved()) {
               return;
            }
         }

         if (this.tickCount > 120 || this.isInWater()) {
            if (destination==null) explode(null);
            else dissipate();
            return;
         }
      }

      this.updateRotation();
      this.setPos(this.getX() + movement.x, this.getY() + movement.y, this.getZ() + movement.z);
   }

   protected boolean canHitEntity(Entity entity) {
      return destination==null && super.canHitEntity(entity)
         && !(entity instanceof EnderDragon)
         && (!(getOwner() instanceof EnderDragon owner)
             || entity instanceof ServerPlayer p && DomainAwareness.allows(owner,p))
         && !(entity instanceof EnderDragonPart)
         && !(entity instanceof EndCrystal)
         && !(entity instanceof PlasmaBolt)
         && !(entity instanceof VoidOrb);
   }

   protected void onHit(HitResult hit) {
      super.onHit(hit);
      if (!this.level().isClientSide()) {
         if (destination==null) explode(hit instanceof EntityHitResult entityHit ? entityHit.getEntity() : null);
         else dissipate();
      }
   }

   private void dissipate() {
      if (level() instanceof ServerLevel level) DragonEffects.plasmaBurst(level, position(), .8f, .32f);
      discard();
   }

   private void explode(@Nullable Entity direct) {
      if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
         if (!(getOwner() instanceof EnderDragon owner)) { discard(); return; }
         var ai = ServerData.intelligence(owner);
         boolean pierces = BEDConfig.on(BEDConfig.DRAGON_PLASMA_PIERCES);
         float scale = this.scale();
         Vec3 center = direct != null ? direct.position().add(0.0, direct.getBbHeight() / 2.0, 0.0) : this.position().add(0.0, this.getBbHeight() / 2.0, 0.0);
         if (direct instanceof LivingEntity target && (!(target instanceof ServerPlayer p)
               || DomainAwareness.allows(owner,p) && ai.claim(p,cast,level.getGameTime()))) {

            target.hurt(pierces ? this.damageSources().indirectMagic(this, owner) : this.damageSources().mobProjectile(this, owner),
               (float)BEDConfig.num(BEDConfig.DRAGON_PLASMA_DAMAGE) * scale*tacticalDamage
            );
         }

         double radius=destination==null?BEDConfig.num(BEDConfig.DRAGON_PLASMA_RADIUS)*scale:isBig()?5:2.65;
         float splash = (float)BEDConfig.num(BEDConfig.DRAGON_PLASMA_SPLASH) * scale*tacticalDamage;

         for (ServerPlayer player : level.players()) {
            if (player != direct && DomainAwareness.allows(owner,player)) {
               double dist = player.position().add(0.0, player.getBbHeight() / 2.0, 0.0).distanceTo(center);
               if (dist <= radius && DomainAwareness.visible(this,center,player.getEyePosition())
                     && ai.claim(player,cast,level.getGameTime())) {

                  if (!player.hurt(pierces ? damageSources().indirectMagic(this, owner) : damageSources().explosion(this, owner),
                        splash * (float)(1.0 - 0.5 * dist / radius))) continue;
                  Vec3 out = player.position().subtract(center);
                  out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
                  double force=destination==null?scale:.33;
                  player.setDeltaMovement(player.getDeltaMovement().add(out.x*.6*force,.35*force,out.z*.6*force));
                  player.hasImpulse = true;
                  player.hurtMarked = true;
               }
            }
         }

         DragonEffects.plasmaBurst(level, center, radius, scale);
         if (destination==null && BEDConfig.on(BEDConfig.DRAGON_PLASMA_CLOUD)) {
            var glow=new AreaEffectCloud(level,center.x,center.y-this.getBbHeight()/2.0,center.z);
            glow.setRadius((float)radius*.7f);
            glow.setRadiusPerTick(-glow.getRadius()/140f);
            glow.setDuration(65);
            glow.setParticle(ParticleTypes.DRAGON_BREATH);
            glow.addEffect(new MobEffectInstance(MobEffects.HARM));
            glow.setOwner(owner);
            if (level.addFreshEntity(glow)) ai.track(glow);
         }
         DragonEffects.shake(level, center, 16.0, Mth.clamp(0.45F * scale, 0.0F, 1.0F), this.isBig() ? 12 : 8);
         DragonEffects.screenFx(level, center, (byte)(this.isBig() ? 2 : 1));
         if (destination==null && BEDConfig.on(BEDConfig.DRAGON_PLASMA_BLOCK_DAMAGE)) {
            level.explode(this, center.x, center.y, center.z, 2.0F * scale, ExplosionInteraction.MOB);
         }

         this.discard();
      }
   }

   public void recreateFromPacket(ClientboundAddEntityPacket packet) {
      super.recreateFromPacket(packet);
      this.setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
   }

   public boolean isPickable() {
      return false;
   }

   public boolean isOnFire() {
      return false;
   }
}
