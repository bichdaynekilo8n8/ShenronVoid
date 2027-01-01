package com.bich.shenron.reborn.entity;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.ServerData;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.DomainAwareness;
import com.bich.shenron.reborn.BEDSounds;
import com.bich.shenron.reborn.monster.DragonPhase2;
import com.bich.shenron.reborn.monster.DragonPhase3;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import org.jetbrains.annotations.Nullable;

public class VoidOrb extends Entity {
   private static final EntityDataAccessor<Integer> DATA_CHARGE = SynchedEntityData.defineId(VoidOrb.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> DATA_BEAM = SynchedEntityData.defineId(VoidOrb.class, EntityDataSerializers.INT);
   public static final int MAX_TARGETS = 8;
   private static final List<EntityDataAccessor<Vector3f>> DATA_TARGETS = targetSlots();
   private static final EntityDataAccessor<Integer> DATA_TARGET_COUNT = SynchedEntityData.defineId(VoidOrb.class, EntityDataSerializers.INT);
   public static final int FLIGHT = 40;
   public static final int CHARGE = 20;
   private static final int LOCK = 8;
   public static final int BEAM_SHOW = 6;
   private static final int GREEN = -11665472;
   private @Nullable EnderDragon owner;
   private Vec3 from = Vec3.ZERO;
   private Vec3 post = Vec3.ZERO;
   private float health;
   private int cooldown;
   private final List<ServerPlayer> targets = new ArrayList<>();
   private final List<Vec3> aims = new ArrayList<>();

   private static List<EntityDataAccessor<Vector3f>> targetSlots() {
      List<EntityDataAccessor<Vector3f>> slots = new ArrayList<>(8);

      for (int i = 0; i < 8; i++) {
         slots.add(SynchedEntityData.defineId(VoidOrb.class, EntityDataSerializers.VECTOR3));
      }

      return List.copyOf(slots);
   }

   public VoidOrb(EntityType<? extends VoidOrb> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public VoidOrb(Level level, EnderDragon owner, Vec3 from, Vec3 post) {
      this((EntityType<? extends VoidOrb>)BEDEntities.VOID_ORB.get(), level);
      this.owner = owner;
      this.from = from;
      this.post = post;
      this.health = (float)BEDConfig.num(BEDConfig.DRAGON_ORB_HEALTH);
      this.cooldown = 20;
      this.setPos(from);
   }

   public @Nullable EnderDragon owner() {
      return this.owner;
   }

   public float charge() {
      return ((Integer)this.entityData.get(DATA_CHARGE)).intValue() / 20.0F;
   }

   public int beam() {
      return (Integer)this.entityData.get(DATA_BEAM);
   }

   public int targetCount() {
      return Math.min((Integer)this.entityData.get(DATA_TARGET_COUNT), 8);
   }

   public Vector3f beamEnd(int i) {
      return (Vector3f)this.entityData.get(DATA_TARGETS.get(i));
   }

   public Vec3 center() {
      return this.position().add(0.0, this.getBbHeight() / 2.0, 0.0);
   }

   protected void defineSynchedData(Builder entityData) {
      entityData.define(DATA_CHARGE, 0);
      entityData.define(DATA_BEAM, 0);

      for (EntityDataAccessor<Vector3f> slot : DATA_TARGETS) {
         entityData.define(slot, new Vector3f());
      }

      entityData.define(DATA_TARGET_COUNT, 0);
   }

   private Vec3 interpolationTarget;
   private int interpolationSteps;

   @Override
   public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
      interpolationTarget = new Vec3(x, y, z);
      interpolationSteps = 2;
      setRot(yaw, pitch);
   }

   public void tick() {
      super.tick();
      if (!(this.level() instanceof ServerLevel level)) {
         if (interpolationSteps > 0) setPos(position().lerp(interpolationTarget, 1.0 / interpolationSteps--));
      } else {
         EnderDragon dragon = this.owner;
         if (dragon != null && dragon.level() == level && !dragon.isRemoved() && !dragon.isDeadOrDying()
               && com.bich.shenron.reborn.BetterEnderDragon.active(dragon)
               && dragon.getPhaseManager().getCurrentPhase().getPhase() != net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.DYING
               && DragonPhase2.active(dragon) && BEDConfig.on(BEDConfig.DRAGON_ORB)) {
            this.move();
            if (DragonPhase3.inTransition(dragon) || DragonPhase2.inTransition(dragon)
                  || ServerData.holdsSupport(dragon, level.getGameTime())) {
               cancelCharge();
               return;
            }
            if (this.tickCount > FLIGHT) {
               int beam = (Integer)this.entityData.get(DATA_BEAM);
               if (beam > 0) {
                  this.entityData.set(DATA_BEAM, beam - 1);
               }

               int charge = (Integer)this.entityData.get(DATA_CHARGE);
               if (charge > 0) {
                  charge++;

                  for (int i = this.targets.size() - 1; i >= 0; i--) {
                     if (!this.valid(this.targets.get(i)) || charge <= CHARGE - LOCK &&
                           (targets.get(i).isInvisible() || !DomainAwareness.visible(this,center(),aimAt(targets.get(i))))) {
                        this.targets.remove(i);
                        this.aims.remove(i);
                     }
                  }

                  if (this.targets.isEmpty()) {
                     this.entityData.set(DATA_CHARGE, 0);
                     this.entityData.set(DATA_TARGET_COUNT, 0);
                     this.cooldown = 20;
                  } else {
                     if (charge <= CHARGE - LOCK) {
                        for (int i = 0; i < this.targets.size(); i++) {
                           ServerPlayer p = targets.get(i);
                           Vec3 diff = aimAt(p).subtract(aims.get(i));
                           this.aims.set(i, aims.get(i).add(diff.lengthSqr() > 1.44 ? diff.normalize().scale(1.2) : diff));
                        }
                     }

                     this.syncEnds(this.aims);
                     if (charge >= 20) {
                        this.fire(level, dragon);
                        this.entityData.set(DATA_CHARGE, 0);
                        this.targets.clear();
                        this.aims.clear();
                        this.cooldown = Math.max(12, (int)Math.round(BEDConfig.num(BEDConfig.DRAGON_ORB_BEAM_INTERVAL) * 20.0
                              * com.bich.shenron.reborn.monster.ai.Config.cooldownScale(DragonPhase3.phase(dragon))));
                     } else {
                        this.entityData.set(DATA_CHARGE, charge);
                     }
                  }
               } else if (--this.cooldown <= 0) {
                  this.targets.clear();
                  this.aims.clear();

                  for (ServerPlayer player : this.pickTargets(level, targetCap(DragonPhase3.active(dragon)))) {
                     this.targets.add(player);
                     this.aims.add(aimAt(player));
                     ServerData.intelligence(dragon).support(player,Action.ORB,level.getGameTime(),CHARGE-1);
                  }

                  if (this.targets.isEmpty()) {
                     this.cooldown = 10;
                  } else {
                     this.entityData.set(DATA_CHARGE, 1);
                     this.syncEnds(this.aims);
                     Vec3 c = this.center();
                     level.playSound(null, c.x, c.y, c.z, (SoundEvent)BEDSounds.ORB_FIRE.value(), SoundSource.HOSTILE, 3.0F, 1.0F);
                  }
               }
            }
         } else {
            this.burst(level, 0.6F);
            this.discard();
         }
      }
   }

   public static int targetCap(boolean phase3) {
      return phase3 && BEDConfig.on(BEDConfig.DRAGON_ORB_MULTI) ? 8 : 1;
   }

   private void syncEnds(List<Vec3> ends) {
      int n = Math.min(ends.size(), 8);

      for (int i = 0; i < n; i++) {
         this.entityData.set(DATA_TARGETS.get(i), ends.get(i).toVector3f());
      }

      this.entityData.set(DATA_TARGET_COUNT, n);
   }

   private void move() {
      if (this.tickCount <= 40) {
         double t = this.tickCount / 40.0;
         double s = t * t * (3.0 - 2.0 * t);
         Vec3 p = this.from.lerp(this.post, s).add(0.0, Math.sin(t * Math.PI) * 6.0, 0.0);
         this.setPos(p);
      } else {
         this.setPos(this.post.x, this.post.y + Math.sin(this.tickCount * 0.08) * 0.5, this.post.z);
      }
   }

   private static Vec3 aimAt(Player player) {
      return player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
   }

   public void cancelCharge() {
      targets.clear();
      aims.clear();
      entityData.set(DATA_TARGET_COUNT, 0);
      entityData.set(DATA_CHARGE, 0);
      entityData.set(DATA_BEAM, 0);
      cooldown = Math.max(20,cooldown);
   }

   private boolean valid(ServerPlayer player) {
      return owner != null && DomainAwareness.allows(owner, player)
            && player.distanceToSqr(this) <= DomainAwareness.ORB_RANGE * DomainAwareness.ORB_RANGE;
   }

   private List<ServerPlayer> pickTargets(ServerLevel level, int cap) {
      var ai = ServerData.intelligence(owner);
      var found = new ArrayList<ServerPlayer>(cap);
      double[] scores = new double[cap];
      int checks = 0;
      for (ServerPlayer player : level.players()) {
         if (!valid(player) || player.isInvisible()) continue;
         if (++checks > 64) break;
         double score = ai.supportScore(player, Action.ORB,level.getGameTime(), CHARGE-1) - player.distanceToSqr(this)/900;
         if (!Double.isFinite(score) || !DomainAwareness.visible(this,center(),aimAt(player))) continue;
         int i = 0;
         while (i < found.size() && scores[i] >= score) i++;
         if (i >= cap) continue;
         if (found.size() == cap) found.removeLast();
         for (int j = found.size(); j > i; j--) scores[j] = scores[j-1];
         scores[i] = score;
         found.add(i,player);
      }
      return found;
   }

   private void fire(ServerLevel level, EnderDragon dragon) {
      Vec3 start = this.center();
      float damage = (float)BEDConfig.num(BEDConfig.DRAGON_ORB_BEAM_DAMAGE);
      List<Vec3> ends = new ArrayList<>();
      Set<ServerPlayer> hit = new HashSet<>();

      for (int slot = 0; slot < aims.size(); slot++) {
         Vec3 aim = aims.get(slot);
         Vec3 dir = aim.subtract(start);
         if (!(dir.lengthSqr() < 1.0E-4)) {
            Vec3 far = aim.add(dir.normalize().scale(3.0));
            if (!DomainAwareness.loaded(level,start,far)) continue;
            Vec3 end = level.clip(new ClipContext(start, far, Block.COLLIDER, Fluid.NONE, this)).getLocation();
            ends.add(end);
            ServerData.intelligence(dragon).orbFired(targets.get(slot),level.getGameTime());

            for (ServerPlayer player : level.players()) {
               if (!hit.contains(player) && this.valid(player) && !player.getBoundingBox().inflate(0.4).clip(start, end).isEmpty()) {
                  if (!ServerData.intelligence(dragon).claim(player,Action.ORB,level.getGameTime())) continue;
                  hit.add(player);

                  player.hurt(this.damageSources().indirectMagic(this, dragon), damage);
               }
            }

            send(level, ParticleTypes.FLASH, end, 1, 0.0, 0.0);
            send(level, ParticleTypes.END_ROD, end, 16, 0.3, 0.2);
            send(level, ParticleTypes.ELECTRIC_SPARK, end, 20, 0.6, 0.5);
            send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -11665472), end, 12, 0.6, 0.0);
            send(level, ParticleTypes.REVERSE_PORTAL, end, 16, 0.4, 0.1);
            level.playSound(null, end.x, end.y, end.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 1.0F, 0.8F);
         }
      }

      if (!ends.isEmpty()) {
         this.syncEnds(ends);
         this.entityData.set(DATA_BEAM, 6);
      }
   }

   public boolean isPickable() {
      return true;
   }

   public boolean hurtClient(DamageSource source) {
      return !this.isInvulnerableTo(source) && source.getEntity() instanceof Player;
   }

   public boolean hurt(DamageSource source, float damage) {
      if (!(level() instanceof ServerLevel level)) return false;
      if (!this.isRemoved() && !this.isInvulnerableTo(source)) {
         boolean bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
         if (!bypass && !(source.getEntity() instanceof Player)) {
            return false;
         } else {
            if (owner != null && source.getEntity() instanceof ServerPlayer p && DomainAwareness.valid(p,level))
               ServerData.intelligence(owner).asset(p,center(),false,level.getGameTime());
            this.health -= bypass ? Float.MAX_VALUE : damage;
            Vec3 c = this.center();
            if (this.health > 0.0F) {
               send(level, ParticleTypes.ELECTRIC_SPARK, c, 12, 0.4, 0.3);
               level.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 2.0F, 0.6F);
               return true;
            } else {
               com.bich.shenron.world.fracture.GuardianImpact.send(level, this, 0,
                     com.bich.shenron.world.fracture.GuardianImpact.Cue.DRAGON_ORB, c, Vec3.ZERO);
               this.burst(level, 1.0F);
               level.playSound(null, c.x, c.y, c.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 3.0F, 0.6F);
               level.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4.0F, 1.2F);
               this.remove(RemovalReason.KILLED);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private void burst(ServerLevel level, float scale) {
      Vec3 c = this.center();
      send(level, ParticleTypes.FLASH, c, 1, 0.0, 0.0);
      send(level, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, -11665472), c, (int)(30.0F * scale), 1.0, 0.0);
      send(level, ParticleTypes.END_ROD, c, (int)(30.0F * scale), 0.3, 0.3 * scale);
      send(level, ParticleTypes.REVERSE_PORTAL, c, (int)(40.0F * scale), 0.5, 0.2);
      send(level, ParticleTypes.ELECTRIC_SPARK, c, (int)(30.0F * scale), 0.8, 0.6);
   }

   private static void send(ServerLevel level, ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
      level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread, spread, speed);
   }

   public boolean shouldBeSaved() {
      return false;
   }

   protected void addAdditionalSaveData(CompoundTag output) {
   }

   protected void readAdditionalSaveData(CompoundTag input) {
   }

   public boolean isOnFire() {
      return false;
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return distance < Mth.square(256.0);
   }
}
