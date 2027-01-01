package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

/** Warden Reborn 2.0.1 attack state machine, owned by a single awakened Guardian. */
public final class AbyssalCombat {
   public static final int NONE = 0;
   public static final int ROAR = 2;
   public static final int SWIPE = 3;
   public static final int SLAM = 4;
   public static final int SONIC = 5;
   public static final int ECHO = 6;
   public static final int SPIKES = 7;
   public static final int SEIZE = 8;
   public static final int BURROW = 9;
   public static final int EMERGE_ATTACK = 10;
   public static final int BEAM = 11;
   public static final int STAGGER = 12;
   public static final int PHASE_ROAR = 13;
   public static final int LEAP = 14;
   public static final int LEAP_LAND = 15;
   public static final int TOTEMS = 16;
   public static final int HARVEST = 17;
   public static final int GRASP = 18;
   public static final int REND = 19;
   public static final int FISSURE = 20;
   public static final int BARRAGE = 21;
   public static final int ENCLOSURE = 22;
   public static final int CASCADE = 23;
   public static final int HEART = 24;
   static final int STATE_COUNT = 25;


   static final GuardianAttack[] CLIPS = {
      GuardianAttack.IDLE, GuardianAttack.IDLE, GuardianAttack.ROAR, GuardianAttack.SWIPE,
      GuardianAttack.SLAM, GuardianAttack.SONIC, GuardianAttack.ECHO, GuardianAttack.SPIKES,
      GuardianAttack.SEIZE, GuardianAttack.BURROW, GuardianAttack.BURROW, GuardianAttack.SOUL_BEAM,
      GuardianAttack.STAGGER, GuardianAttack.PHASE, GuardianAttack.LEAP, GuardianAttack.LEAP,
      GuardianAttack.SHRIEKER, GuardianAttack.HARVEST, GuardianAttack.GRASP,
      GuardianAttack.ABYSSAL_REND, GuardianAttack.SCULK_FISSURE, GuardianAttack.SONIC_BARRAGE,
      GuardianAttack.GRAVE_ENCLOSURE, GuardianAttack.RESONANCE_CASCADE, GuardianAttack.HEART_OF_THE_ABYSS
   };
   private final Warden boss;
   private final GuardianEncounter encounter;
   private final List<Entity> children = new ArrayList<>();
   private Player targetPlayer;
   private int state;
   private long start;
   private float beamLength, beamPitch;
   private int hudCue;

   private int attackTicks, realAge;
   private long lastTick = Long.MIN_VALUE, turnedAt = Long.MIN_VALUE;
   private AbyssalTiming.Timeline timeline;
   private int globalCooldown = 40;
   final AbyssalBrain brain;
   private long now;
   private Vec3 lockedAim = Vec3.ZERO;
   private Vec3 burrowFrom, burrowTo;
   private float lockedYaw;
   private boolean facingLocked;
   private boolean burrowed;
   private Vec3 burrowPos = Vec3.ZERO;
   private SculkMound mound;
   private Vec3 sonicDir = Vec3.ZERO;
   private boolean sonicLocked;
   private boolean bigHit;
   private float beamYaw;
   private float beamSweep = 1.0F;
   private final Map<UUID, Vec3> echoPositions = new HashMap<>();
   private final Map<UUID, Vec3> heard = new HashMap<>();
   private LivingEntity seized;
   private Vec3 leapFrom = Vec3.ZERO;
   private Vec3 leapTo = Vec3.ZERO;
   private final List<SoulOrb> orbs = new ArrayList<>();
   private AbyssalTerrain.Enclosure enclosure;
   private Vec3[] fissure = new Vec3[0];
   private final List<ShriekerTotem> linkedTotems = new ArrayList<>(3);
   private final Map<UUID, Integer> orbAssignments = new HashMap<>();
   private Vec3 linkFrom = Vec3.ZERO, linkTo = Vec3.ZERO;
   private long linkUntil;
   private boolean reverseRend;
   private final List<Vec3> graspPoints = new ArrayList<>();
   private float seizeBreakDamage;

   AbyssalCombat(Warden boss, GuardianEncounter encounter) {
      this.boss = boss;
      this.encounter = encounter;
      this.brain = new AbyssalBrain(boss, encounter.abyssalControls);
      now = boss.level().getGameTime();
      globalCooldown = encounter.recoverAt <= 0 ? 40 : (int)Math.clamp(encounter.recoverAt - now, 0, 600);
      boss.setPose(net.minecraft.world.entity.Pose.STANDING);
      boss.setInvisible(false);
      boss.setNoGravity(false);
      boss.getNavigation().stop();
   }

   private int getPhase() { return encounter.combatPhase; }

   boolean controls(Warden entity) { return entity == boss; }

   void tick(long time) {
      if (lastTick == time) return;
      lastTick = time;
      boolean debug = WRConfig.debugAI.get();
      long began = debug ? System.nanoTime() : 0;
      now = time;
      children.removeIf(Entity::isRemoved);
      if (state != NONE && targetPlayer != null && !brain.senses.valid(targetPlayer)) {
         targetPlayer = null;
         if (state != PHASE_ROAR && state != STAGGER && state != LEAP_LAND && state != EMERGE_ATTACK
               && !(state == LEAP && attackTicks > timeline.authoredRelease()) && !(state == BEAM && attackTicks > timeline.authoredRelease())
               && !(state == SONIC && sonicLocked) && state != HEART && state != CASCADE && state != ENCLOSURE) cancelAttack();
      }
      decayCooldowns();
      updatePhase();
      targetPlayer = brain.tick(now, getPhase(), state, globalCooldown > 0, children, targetPlayer);
      if (state == NONE && globalCooldown > 0 && brain.recoveryStart >= 0) {
         int remaining = brain.recovery(now, globalCooldown);
         if (remaining < globalCooldown) {
            globalCooldown = remaining;
            encounter.recoverAt = now + remaining;
            dirty();
         }
      }
      if (state != NONE) {
         advanceAttack();
      } else if (globalCooldown <= 0 && (targetPlayer != null || heartReady())) {
         int choice = heartReady() ? HEART : brain.choose(now, encounter.abyssalUntil, usableTotems());
         if (choice != NONE) {
            startAttack(choice);
            advanceAttack();
         }
      }
      if (debug) brain.debug(now, state, System.nanoTime() - began);
      boolean link = state == CASCADE && now < linkUntil;
      boolean beamHint = state == BEAM && beamLength == 0 && hudCue != 0 && realAge <= timeline.release();
      Vec3 from = link ? linkFrom : beamLength > 0 || beamHint ? chestPos() : Vec3.ZERO;
      Vec3 to = link ? linkTo : beamLength > 0 ? from.add(beamDirection(boss.getYRot(), beamPitch).scale(beamLength))
            : beamHint ? beamEnd(from,boss.yBodyRot-50*beamSweep,beamPitch) : Vec3.ZERO;
      GuardianAppearance.combat(boss, new GuardianAppearance.Combat(CLIPS[state], getPhase(), start,
            from, to, link ? (float)from.distanceTo(to) : beamLength, state == LEAP_LAND || state == EMERGE_ATTACK ? start : -1));
      Vec3 visualAim = switch (state) {
         case SEIZE -> seized == null ? null : seized.getBoundingBox().getCenter();
         case FISSURE -> forward(2);
         case SPIKES, SONIC, GRASP, ENCLOSURE, LEAP -> lockedAim;
         default -> null;
      };
      GuardianAppearance.abyssalVisualAim(boss, visualAim);
      GuardianAppearance.abyssalCue(boss, start, state == NONE ? 0 : hudCue);
   }

   private boolean heartReady() {
      return getPhase() == 3 && !encounter.abyssalHeartUsed && boss.isAlive()
            && boss.getHealth() <= boss.getMaxHealth() * .20F && boss.onGround()
            && AbyssalTactics.enabled(HEART);
   }

   float incoming(DamageSource source, float amount) {
      if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
      if (burrowed || state == PHASE_ROAR || isAlly(source.getEntity())) return 0;
      if (source.is(DamageTypeTags.IS_PROJECTILE)) {
         amount *= 1 - WRConfig.projectileDamageReduction.get();
      }
      if (state == STAGGER || state == HEART && realAge >= 120)
         amount *= WRConfig.staggerDamageMultiplier.get();
      return amount;
   }

   void damaged(float amount) {
      if (state == SEIZE && seized != null && (seizeBreakDamage += amount) >= boss.getMaxHealth() * .04F)
         releaseSeized(true);
   }

   void threat(ServerPlayer player, float damage, boolean projectile, long time) {
      brain.senses.hurt(player, damage, projectile, time, brain.recoveryStart);
   }

   boolean spawn(Entity child) { return spawn(child, brain.outcome()); }

   boolean spawn(Entity child, AbyssalOutcome outcome) {
      if (children.size() >= 96) return false;
      if (child instanceof SculkSpike || child instanceof SonicWave || child instanceof LeapMarker || child instanceof SculkHand) {
         int limit = child instanceof SculkSpike ? 36 : child instanceof SonicWave ? 16 : child instanceof SculkHand ? 6 : 18;
         int count = 0;
         for (var existing : children) {
            if (existing.getType() != child.getType() || existing.isRemoved()) continue;
            if (++count >= limit || child instanceof SculkSpike && existing.distanceToSqr(child) < .81) return false;
         }
      }
      if (child.level() != boss.level() || !AbyssalTerrain.loaded(child.level(), child.getBoundingBox())) return false;
      if (child instanceof FxEntity fx) fx.outcome = outcome;
      if (child instanceof SculkSpike spike) spike.outcome = outcome;
      if (child instanceof ShriekerTotem totem) totem.outcome = outcome;
      child.getPersistentData().putLong(GuardianCombat.ENCOUNTER, encounter.started);
      child.getPersistentData().putUUID(GuardianCombat.OWNER, boss.getUUID());
      if (!boss.level().addFreshEntity(child)) return false;
      if (outcome != null) {
         int ticks = child instanceof ShriekerTotem ? 670 : child instanceof SculkSpike spike ? spike.remainingTicks()
               : child instanceof SculkHand ? 52 : child instanceof SonicWave || child instanceof Shockwave
               ? ((FxEntity)child).getLifetime() : 0;
         if (ticks > 0) outcome.waitFor(child.level().getGameTime() + ticks + 1);
      }
      children.add(child);
      return true;
   }

   public static void deathFrame(Warden warden) {
      if (!(warden.level() instanceof ServerLevel level)) return;
      int tick = warden.deathTime;
      if (tick == 1) AbyssalShake.sendShake(level, warden.getX(), warden.getY(), warden.getZ(), 40, .5F, 90);
      if (tick % 4 == 0) level.sendParticles(WRParticles.SOUL_WISP.get(), warden.getX(),
            warden.getY() + 1.5 + warden.getRandom().nextDouble(), warden.getZ(), 3, .5, .5, .5, .03);
      if (tick == 96) {
         level.addFreshEntity(new EchoPulse(level, warden.position(), 10, 16));
         level.sendParticles(WRParticles.SOUL_WISP.get(), warden.getX(), warden.getY() + 1.5, warden.getZ(), 40, .8, 1.2, .8, .12);
         warden.playSound(WRSounds.BOSS_SONIC_BOOM.get(), 4, .6F);
      }
   }

   void clear() {
      releaseSeized(false);
      if (state != NONE) finishSkill(true);
      if (state == LEAP) boss.setDeltaMovement(Vec3.ZERO);
      surfaceIfBurrowed();
      boss.setNoGravity(false);
      boss.getNavigation().stop();
      for (Entity child : children) child.discard();
      children.clear();
      brain.clear();
      orbs.clear();
      targetPlayer = null;
   }

   private static Vec3 beamDirection(float yaw, float pitch) {
      float yr = yaw * (float) (Math.PI / 180.0);
      float pr = pitch * (float) (Math.PI / 180.0);
      return new Vec3(-Mth.sin(yr) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(yr) * Mth.cos(pr));
   }

   private void decayCooldowns() {
      if (this.globalCooldown > 0) {
         this.globalCooldown--;
      }

      if (targetPlayer != null && state != HEART && boss.tickCount % (getPhase() == 3 ? 28 : getPhase() == 2 ? 37 : 46) == 0) {
         GuardianAppearance.heartbeat(boss);
         boss.playSound(WRSounds.BOSS_HEARTBEAT.get(), 3.0F, this.getPhase() == 3 ? 1.15F : 0.95F);
      }
   }

   private void updatePhase() {
      float frac = boss.getHealth() / boss.getMaxHealth();
      int want = frac > 0.7F ? 1 : (frac > 0.35F ? 2 : 3);
      if (want > getPhase() && state != PHASE_ROAR) {
         if (state != NONE) finishSkill(true);
         if (state == LEAP) boss.setDeltaMovement(Vec3.ZERO);
         encounter.combatPhase++;
         for (SoulOrb orb : orbs) if (!orb.isLaunched()) orb.discard();
         orbs.clear();
         for (var child : children) if (child instanceof SculkHand) child.discard();
         releaseSeized(false);
         surfaceIfBurrowed();
         boss.setNoGravity(false);
         setBeamLength(0);
         startAttack(PHASE_ROAR);
      }
   }

   private List<Player> contacts(double radius) {
      var result = new ArrayList<Player>();
      for (var profile : brain.senses.memory.values()) {
         if (!profile.fresh(now) || profile.last.distanceToSqr(boss.position()) > radius * radius
               || encounter.abyssalControls.protectedFrom(profile.id, -1, now)) continue;
         Player player = brain.senses.resolve(profile);
         if (player != null) result.add(player);
      }
      return result;
   }

   private List<Player> nearbyPlayers(double radius) {
      return boss.level().getEntitiesOfClass(Player.class, boss.getBoundingBox().inflate(radius), brain.senses::valid);
   }

   private void startAttack(int state) {
      timeline = AbyssalTiming.timeline(state, getPhase());
      realAge = 0;
      brain.begin(state, now);
      if (state == HEART) {
         encounter.abyssalHeartUsed = true;
         if (brain.outcome() != null) brain.outcome().damageScale(damageScale(HEART));
      }
      if (state == HARVEST || state == HEART) orbAssignments.clear();
      if (state != LEAP_LAND && state != EMERGE_ATTACK) {
         facingLocked = false;
         lockedAim = brain.aim(state, now, 0);
         if (state != PHASE_ROAR && state != STAGGER) {
            // Save a conservative deadline before the first frame, even if the server stops mid-cast.
            int duration = timeline.duration();
            if (state == BURROW) duration += AbyssalTiming.duration(EMERGE_ATTACK, getPhase());
            if (state == LEAP) duration += AbyssalTiming.duration(LEAP_LAND, getPhase());
            encounter.abyssalUntil[state] = now + duration + cooldown(state);
            encounter.recoverAt = now + duration + AbyssalTiming.phase(getPhase()).recoveryMax();
         } else encounter.recoverAt = now + timeline.duration() + AbyssalTiming.phase(getPhase()).recoveryMax();
         dirty();
      }
      this.attackTicks = 0;
      hudCue = 0;
      this.bigHit = false;
      this.sonicLocked = false;
      this.state = state;
      start = boss.level().getGameTime();
      boss.getNavigation().stop();
   }

   static int logical(int skill) {
      return skill == LEAP_LAND ? LEAP : skill == EMERGE_ATTACK ? BURROW : skill;
   }

   private void dirty() {
      FractureData.get(((ServerLevel)boss.level()).getServer()).setDirty();
   }

   private int cooldown(int skill) {
      return AbyssalTiming.phase(getPhase()).cooldown(GuardianCombatConfig.cooldown(CLIPS[logical(skill)]));
   }

   private void finishSkill(boolean interrupted) {
      int skill = logical(state);
      if (skill != STAGGER && skill != PHASE_ROAR && skill != NONE)
         encounter.abyssalUntil[skill] = now + cooldown(skill);
      if (interrupted && brain.outcome() != null) {
         var receipt = brain.outcome();
         children.forEach(child -> {
            if (child instanceof FxEntity fx && fx.outcome == receipt
                  || child instanceof SculkSpike spike && spike.outcome == receipt) child.discard();
         });
      }
      linkedTotems.forEach(totem -> totem.reserveCascade(now));
      linkedTotems.clear();
      enclosure = null;
      linkUntil = 0;
      brain.finish(now, interrupted);
      dirty();
   }

   private void cancelAttack() {
      releaseSeized(false);
      surfaceIfBurrowed();
      if (state == LEAP) boss.setDeltaMovement(Vec3.ZERO);
      boss.setNoGravity(false);
      setBeamLength(0);
      for (var orb : orbs) if (!orb.isLaunched()) orb.discard();
      orbs.clear();
      finishSkill(true);
      recover();
   }

   private void endAttack() {
      finishSkill(false);
      recover();
   }

   private void recover() {
      var phase = AbyssalTiming.phase(getPhase());
      int ordinary = phase.recoveryMin() + boss.getRandom().nextInt(phase.recoveryMax() - phase.recoveryMin() + 1);
      globalCooldown = brain.recovery(now, ordinary);
      encounter.recoverAt = now + globalCooldown;
      state = NONE;
   }

   private void advanceAttack() {
      int previous = state;
      runFrames(previous);
      // Landing and eruption run frame zero on the same tick as the transition.
      if (state != NONE && state != previous) runFrames(state);
   }

   private void runFrames(int skill) {
      var schedule = AbyssalTiming.timeline(skill, getPhase());
      if (schedule != timeline) {
         // A server config reload may change the speed mid-cast. Keep the first unconsumed event.
         timeline = schedule;
         realAge = timeline.at(attackTicks);
      }
      start = now - realAge;
      int last = schedule.frame(realAge);
      if (!facingLocked && targetPlayer != null && realAge > 0 && skill != LEAP && skill != BURROW
            && realAge % AbyssalTiming.phase(getPhase()).aimTicks() == 0
            && (schedule.lock() < 0 || realAge < schedule.lock())) lockedAim = brain.aim(skill, now, realAge);
      while (state == skill && attackTicks <= last) {
         int frame = attackTicks++;
         tickAttack(skill, frame);
      }
      if (state == skill) realAge++;
   }

   private void tickAttack(int s, int t) {
      LivingEntity target = targetPlayer;
      if (t == timeline.authoredLock()) {
         facingLocked = true;
         lockedYaw = boss.getYRot();
      }
      if (facingLocked && s != BEAM) {
         boss.setYRot(lockedYaw);
         boss.yBodyRot = boss.yHeadRot = lockedYaw;
      }
      switch (s) {
         case ROAR -> tickRoar(t, target);
         case SWIPE -> tickSwipe(t, target);
         case SLAM -> tickSlam(t, target);
         case SONIC -> tickSonic(t, target);
         case ECHO -> tickEcho(t, target);
         case SPIKES -> tickSpikes(t, target);
         case SEIZE -> tickSeize(t, target);
         case BURROW -> tickBurrow(t, target);
         case EMERGE_ATTACK -> tickEmergeAttack(t);
         case BEAM -> tickBeam(t, target);
         case STAGGER -> tickStagger(t);
         case PHASE_ROAR -> tickPhaseRoar(t);
         case LEAP -> tickLeap(t, target);
         case LEAP_LAND -> tickLeapLand(t);
         case TOTEMS -> tickTotems(t, target);
         case HARVEST -> tickHarvest(t, target);
         case GRASP -> tickGrasp(t, target);
         case REND -> tickRend(t,target);
         case FISSURE -> tickFissure(t,target);
         case BARRAGE -> tickBarrage(t,target);
         case ENCLOSURE -> tickEnclosure(t,target);
         case CASCADE -> tickCascade(t,target);
         case HEART -> tickHeart(t);
         default -> endAttack();
      }
   }

   private void faceTarget(LivingEntity target, float maxTurn) {
      if (target != null && !facingLocked && turnedAt != now) {
         turnedAt = now;
         double dx = lockedAim.x - boss.getX();
         double dz = lockedAim.z - boss.getZ();
         float want = (float)(Mth.atan2(dz, dx) * 180.0F / (float)Math.PI) - 90.0F;
         boss.setYRot(Mth.approachDegrees(boss.getYRot(), want, maxTurn));
         boss.yBodyRot = boss.getYRot();
         boss.yHeadRot = boss.getYRot();
      }
   }

   public Vec3 chestPos() {
      return AbyssalTiming.chest(boss.position());
   }

   private Vec3 forward(double dist) {
      Vec3 f = Vec3.directionFromRotation(0.0F, boss.yBodyRot);
      return boss.position().add(f.scale(dist));
   }

   private float dmg(double base) {
      return (float)(base * damageScale(state));
   }

   private float damageScale(int skill) {
      return (float)(WRConfig.damageMultiplier.get() * AbyssalTiming.phase(getPhase()).damage(skill));
   }

   private float tunedDamage() { return dmg(GuardianCombatConfig.damage(CLIPS[state])); }

   private void chestSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
      if (boss.isSilent()) return;
      Vec3 source = chestPos();
      boss.level().playSound(null,source.x,source.y,source.z,sound,boss.getSoundSource(),volume,pitch);
   }

   private void shake(float strength, int duration, double radius) {
      if (boss.level() instanceof ServerLevel server) {
         AbyssalShake.sendShake(server, boss.getX(), boss.getY(), boss.getZ(), radius, strength, duration);
      }
   }

   private boolean isAlly(Entity e) {
      return e instanceof Warden || e instanceof SculkSpawn || e instanceof ShriekerTotem;
   }

   private boolean valid(LivingEntity e) {
      return e != boss && !this.isAlly(e) && e.isAlive() && DomainBoundary.forEntity(e) == DomainBoundary.forEntity(boss)
            && (!(e instanceof Player player) || brain.senses.valid(player));
   }

   boolean protectedTarget(LivingEntity victim, long time) {
      return encounter.abyssalControls.protectedFrom(victim.getUUID(), -1, time);
   }

   private boolean strike(LivingEntity victim, DamageSource source, float damage) {
      var receipt = brain.outcome();
      if (receipt != null) {
         if (receipt.protectedTarget(victim)) return false;
         damage = receipt.permitted(victim, damage);
      }
      if (damage <= 0) return false;
      float before = victim.getHealth();
      boolean hit = victim.hurt(source, damage);
      brain.commit(now, false);
      if (hit && boss.level() instanceof ServerLevel level
            && (state == SWIPE || state == SEIZE || state == SLAM || state == GRASP || state == REND || state == LEAP_LAND))
         GuardianImpact.send(level, boss, start, GuardianImpact.Cue.SCULK_CONTACT, victim.getBoundingBox().getCenter(), boss.getLookAngle());
      if (hit && receipt != null) {
         receipt.damageAccepted(victim, damage);
         receipt.applied(victim, before);
      }
      return hit;
   }

   private void push(LivingEntity e, Vec3 v) {
      if (protectedTarget(e, now) && (brain.outcome() == null || brain.outcome().protectedTarget(e))) return;
      if (!AbyssalTerrain.sweep(e,e.position(),e.position().add(v))) return;
      var before = e.getDeltaMovement();
      e.push(v.x, v.y, v.z);
      if (brain.outcome() != null) brain.outcome().displaced(e, e.getDeltaMovement().distanceTo(before));
      e.hurtMarked = true;
      if (e instanceof ServerPlayer sp) {
         sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
      }
   }

   private void groundDebris(int count, double spread) {
      if (boss.level() instanceof ServerLevel server) {
         server.sendParticles(com.bich.shenron.registry.ModParticles.ABYSS_SHARD.get(),
               boss.getX(),boss.getY()+.18,boss.getZ(),Math.min(count,12),spread*.64,.16,spread*.64,.13);
      }
   }

   private void tickRoar(int t, LivingEntity target) {
      this.faceTarget(target, 10.0F);
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 4.0F, 1.0F);
      }

      if (t == timeline.authoredRelease()) {
         this.shake(0.7F, 20, 30.0);
         this.spawnEchoPulse(8.0F, 10);

         for (Player p : this.nearbyPlayers(7.0)) {
            if (p.distanceToSqr(boss) > 49 || protectedTarget(p,now)
                  || !AbyssalTerrain.clear(boss,chestPos(),p.getBoundingBox().getCenter())) continue;
            strike(p, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.ROAR)));
            Vec3 away = p.position().subtract(boss.position()).normalize();
            this.push(p, new Vec3(away.x * 1.8, 0.6, away.z * 1.8));
            p.addEffect(new MobEffectInstance(WREffects.SCULK_DAZE, 80, 0));
         }
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void lunge(Vec3 direction, double speed, double lift) {
      Vec3 step = new Vec3(direction.x * speed, lift, direction.z * speed);
      Vec3 to = boss.position().add(step);
      if (!AbyssalTerrain.sweep(boss, boss.position(), to) || !AbyssalTerrain.dry(boss, boss.getBoundingBox().move(step))
            || AbyssalTerrain.floor(boss.level(), to, 0, 1) == null) return;
      boss.setDeltaMovement(step);
      boss.hasImpulse = true;
   }

   private void tickSwipe(int t, LivingEntity target) {
      if (t == 0) boss.playSound(WRSounds.BOSS_AMBIENT.get(),1.15F,.72F);
      this.faceTarget(target, t < timeline.authoredLock() ? 20.0F : 6.0F);
      if (t == 3 && target != null && boss.position().distanceTo(lockedAim) > 3.5) {
         Vec3 d = lockedAim.subtract(boss.position()).normalize();
         lunge(d, .8, .2);
      }

      if (t == timeline.authoredRelease()) {
         boss.playSound(WRSounds.BOSS_ATTACK.get(), 3.0F, 0.8F);
         this.meleeArc(5.5, 0.55, GuardianCombatConfig.damage(GuardianAttack.SWIPE), 0.6);
         this.shake(0.75F, 12, 20.0);
      }

      if (t == timeline.authoredActiveEnd() - 1) {
         boss.playSound(WRSounds.BOSS_ATTACK.get(), 3.0F, 1.1F);
         boolean finisher = getPhase() == 3 && bigHit;
         this.meleeArc(finisher ? 5.2 : 5.0, finisher ? .37 : .23,
               GuardianCombatConfig.damage(GuardianAttack.SWIPE) * (finisher ? 1.12 : 1), finisher ? 1.5 : .9);
         this.shake(0.3F, 6, 16.0);
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void meleeArc(double range, double minDot, double damage, double knock) {
      Vec3 facing = Vec3.directionFromRotation(0.0F, boss.yBodyRot);

      for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(range, 3.0, range), this::valid)) {
         Vec3 to = e.position().subtract(boss.position());
         Vec3 flat = new Vec3(to.x, 0.0, to.z);
         if (!(flat.length() > range)
            && !(Math.abs(to.y) > 4.0)
            && !(facing.dot(flat.normalize()) < minDot)
            && AbyssalTerrain.clear(boss, chestPos(), e.getEyePosition())
            && strike(e, boss.damageSources().mobAttack(boss), this.dmg(damage))) {
            Vec3 n = flat.normalize();
            this.push(e, new Vec3(n.x * knock, 0.35, n.z * knock));
            this.bigHit = true;
         }
      }
   }

   private void tickSlam(int t, LivingEntity target) {
      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 14.0F);
      }

      if (t == 2) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 2.5F, 1.4F);
      }

      if (t == timeline.authoredRelease()) {
         boss.playSound(WRSounds.BOSS_SLAM.get(), 4.0F, 1.0F);
         this.shake(1.3F, 26, 32.0);
         Vec3 projectedHand = forward(2.6);
         Vec3 hand = AbyssalTerrain.floor(boss.level(),projectedHand,1,2);
         if (hand == null || !AbyssalTerrain.clear(boss,chestPos(),hand.add(0,.45,0))) return;

         var wave = new Shockwave(boss.level(), boss, hand, WRConfig.slamRadius.get().floatValue(), 16,
               dmg(GuardianCombatConfig.damage(GuardianAttack.SLAM)));
         for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, new AABB(hand, hand).inflate(2.2, 2.0, 2.2), this::valid)) {
            if (!AbyssalTerrain.clear(boss,chestPos(),e.getBoundingBox().getCenter())) continue;
            if (strike(e, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.SLAM)))) {
               wave.exclude(e);
               this.push(e, new Vec3(0.0, 0.8, 0.0));
               this.bigHit = true;
            }
         }

         spawn(wave);
         spawn(new EchoPulse(boss.level(), hand.add(0.0, 0.1, 0.0), (WRConfig.slamRadius.get()).floatValue(), 18));
         this.groundDebris(40, 1.6);
      }

      if (t >= timeline.authoredEnd()) {
         this.finishBigAttack(SLAM, 0.6F);
      }
   }

   private void finishBigAttack(int state, float staggerChance) {
      if (!this.bigHit && (brain.outcome() == null || brain.outcome().damage == 0) && boss.getRandom().nextFloat() < staggerChance) {
         finishSkill(false);
         this.startAttack(STAGGER);
      } else {
         endAttack();
      }
   }

   private void tickSonic(int t, LivingEntity target) {
      if (t == 0) {
         chestSound(WRSounds.BOSS_SONIC_CHARGE.get(),3.5F,1.0F);
      }

      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 12.0F);
      }

      if (t == timeline.authoredLock() && target != null) {
         lockedAim = brain.aim(SONIC,now,realAge);
         if (!AbyssalTerrain.sonic(boss, chestPos(), lockedAim.add(0, 1.45, 0))) { cancelAttack(); return; }
         this.sonicDir = lockedAim.add(0, 1.45, 0).subtract(this.chestPos()).normalize();
         this.sonicLocked = true;
      }

      if (t == timeline.authoredRelease() && this.sonicLocked) {
         chestSound(WRSounds.BOSS_SONIC_BOOM.get(),4.0F,1.0F);
         this.shake(0.5F, 12, 30.0);
         if (fireSonicWave(sonicDir, dmg(GuardianCombatConfig.damage(GuardianAttack.SONIC)))) {
            hudCue = 1;
            brain.commit(now, false);
         }
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private boolean fireSonicWave(Vec3 dir, float damage) {
      SonicWave wave = new SonicWave(boss.level(), boss, chestPos(), dir, damage);
      return spawn(wave);
   }

   private void spawnEchoPulse(float radius, int life) {
      EchoPulse pulse = new EchoPulse(boss.level(), boss.position().add(0.0, 0.1, 0.0), radius, life);
      spawn(pulse);
   }

   private void tickEcho(int t, LivingEntity target) {
      this.faceTarget(target, 6.0F);
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_SONIC_CHARGE.get(), 2.5F, 0.6F);
      }

      if (t == timeline.authoredRelease()) {
         boss.playSound(WRSounds.BOSS_ECHO.get(), 4.0F, 1.0F);
         this.spawnEchoPulse(24.0F, 20);
         if (boss.level() instanceof ServerLevel level)
            GuardianImpact.send(level, boss, start, GuardianImpact.Cue.SCULK_ECHO, boss.position(), boss.getLookAngle());
         this.echoPositions.clear();
         this.heard.clear();

         for (Player p : this.nearbyPlayers(24.0)) {
            if (this.echoPositions.size() >= 32 || p.distanceToSqr(boss) > 576) continue;
            this.echoPositions.put(p.getUUID(), p.position());
            p.displayClientMessage(Component.translatable("message.shenronvoid.listening"), true);
         }
      }

      if (t > timeline.authoredRelease() && t < timeline.authoredImpact()) {
         for (UUID listener : echoPositions.keySet()) {
            if (!(((ServerLevel)boss.level()).getEntity(listener) instanceof Player p) || !valid(p)
                  || p.distanceToSqr(boss) > 576) continue;
            Vec3 start = this.echoPositions.get(p.getUUID());
            if (start != null && !this.heard.containsKey(p.getUUID())) {
               double moved = Math.sqrt(Math.pow(p.getX() - start.x, 2.0) + Math.pow(p.getZ() - start.z, 2.0));
               boolean quiet = p.isSteppingCarefully() && moved < 2.5;
               if (moved > 0.7 && !quiet || p.getY() - start.y > 0.3) {
                  var contact = brain.senses.echo(p, now);
                  if (contact == null) continue;
                  this.heard.put(p.getUUID(), contact.last.add(0, 1.45, 0));
                  if (boss.level() instanceof ServerLevel server && heard.size() <= 8)
                     server.sendParticles(WRParticles.SOUL_WISP.get(),contact.last.x,contact.last.y+.48,contact.last.z,
                           3,.22,.16,.22,.045);
                  p.displayClientMessage(Component.translatable("message.shenronvoid.heard"), true);
                  boss.playSound(WRSounds.BOSS_SONIC_CHARGE.get(), 2.0F, 1.6F);
               }
            }
         }
      }

      if (t == timeline.authoredImpact()) {
         boolean fired = false;
         for (UUID id : this.heard.keySet()) {
            if (((ServerLevel)boss.level()).getEntity(id) instanceof Player p && valid(p)) {
               Vec3 point = heard.get(id);
               if (AbyssalTerrain.sonic(boss,chestPos(),point))
                  fired |= fireSonicWave(point.subtract(chestPos()).normalize(),tunedDamage());
            }
         }

         if (fired) {
            hudCue = 1;
            brain.commit(now, false);
            boss.playSound(WRSounds.BOSS_SONIC_BOOM.get(), 4.0F, 0.8F);
         }
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void tickSpikes(int t, LivingEntity target) {
      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 15.0F);
      }

      if (t == 0) {
         boss.playSound(WRSounds.BOSS_SPIKES.get(), 3.5F, 0.9F);
      }

      if (t == timeline.authoredRelease() && target != null) {
         int before = children.size();
         Vec3 direction = horizontal(boss.position(),lockedAim);
         var profile = brain.contact(targetPlayer,now);
         Vec3 velocity = profile == null ? Vec3.ZERO : profile.velocity.multiply(1,0,1);
         int pattern = spikePattern(velocity,direction,profile != null && profile.shield > .7);
         if (pattern == 2) {
            for (int i = 0; i < 10; i++) {
               double angle = Math.TAU*i/10;
               spawnSpike(lockedAim.add(Math.cos(angle)*3.2,0,Math.sin(angle)*3.2),14,tunedDamage());
            }
         } else if (pattern == 3) {
            Vec3 across = new Vec3(-velocity.z,0,velocity.x).normalize();
            for (int i = -3; i <= 3; i++) spawnSpike(lockedAim.add(across.scale(i*1.35)),10+Math.abs(i)*2,tunedDamage());
         } else {
            Vec3 at = boss.position();
            for (int i=0; i<12; i++) {
               Vec3 floor = AbyssalTerrain.surface(boss,at,at.add(direction.scale(1.35)));
               if (floor == null) break;
               at = floor;
               spawnSpike(at,6+i,tunedDamage());
            }
         }
         if (children.size() > before) {
            hudCue = pattern;
            brain.commit(now,false);
         }
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   static int spikePattern(Vec3 velocity, Vec3 facing, boolean shield) {
      if (shield || velocity.horizontalDistanceSqr() < .012) return 2;
      return Math.abs(velocity.normalize().dot(facing)) < .72 ? 3 : 1;
   }

   private boolean spawnSpike(Vec3 at, int warmup, float damage) {
      Vec3 floor = AbyssalTerrain.floor(boss.level(),at,1,2);
      if (floor == null) return false;
      var volume = new AABB(floor,floor.add(0,1.8,0)).inflate(.42,0,.42);
      return AbyssalTerrain.dry(boss,volume) && boss.level().noBlockCollision(boss,volume)
            && spawn(new SculkSpike(boss.level(),floor.x,floor.y,floor.z,warmup,boss,damage)
                  .linger(state == ENCLOSURE ? Math.max(0,80-22-warmup) : 0));
   }

   private void tickSeize(int t, LivingEntity target) {
      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 18.0F);
      }

      if (t == 4) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 2.5F, 1.5F);
         if (target != null && boss.position().distanceTo(lockedAim) > 3.0) {
            Vec3 d = lockedAim.subtract(boss.position()).normalize();
            lunge(d, 1, .15);
         }
      }

      if (t == timeline.authoredRelease()) {
         Vec3 hand = this.forward(2.4).add(0.0, 1.4, 0.0);
         LivingEntity best = null;

         for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, new AABB(hand, hand).inflate(1.9, 1.8, 1.9), this::valid)) {
            if (e == target && e.getBbHeight() <= 3.0F && e.distanceToSqr(boss) <= 4.4*4.4
                  && horizontal(boss.position(),e.position()).dot(Vec3.directionFromRotation(0,boss.yBodyRot)) > .63 && AbyssalTerrain.clear(boss, chestPos(), e.getEyePosition())) {
               best = e;
            }
         }

         if (best != null && brain.outcome() != null && brain.outcome().grab(best, 30)) {
            this.seized = best;
            hudCue = 1;
            brain.commit(now, true);
            this.seizeBreakDamage = 0.0F;
            boss.playSound(WRSounds.BOSS_ATTACK.get(), 3.0F, 0.6F);
            if (best instanceof Player p) {
               p.displayClientMessage(Component.translatable("message.shenronvoid.seized"), true);
            }
         }
      }

      if (this.seized != null) {
         if (this.seized.level() != boss.level() || !this.seized.isAlive() || this.seized.isRemoved()) {
            if (brain.outcome() != null) brain.outcome().release(seized);
            this.seized = null;
         } else if (t > timeline.authoredRelease() && t < timeline.authoredImpact()) {
            Vec3 hold = this.forward(1.9).add(0.0, 2.2, 0.0);
            Vec3 at = hold.add(0, -seized.getBbHeight() / 2, 0);
            if (!valid(seized) || !AbyssalTerrain.sweep(seized,seized.position(),at) || !AbyssalTerrain.clear(seized,seized.getEyePosition(),hold)) {
               releaseSeized(false);
               return;
            }
            this.seized.teleportTo(at.x, at.y, at.z);
            this.seized.setDeltaMovement(Vec3.ZERO);
            this.seized.fallDistance = 0.0F;
            if (t % 4 == 2 && t >= 18) {
               strike(this.seized, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.SEIZE) * .25));
            }
         } else if (t == timeline.authoredImpact()) {
            hudCue = 2;
            Vec3 f = Vec3.directionFromRotation(0.0F, boss.yBodyRot + 40.0F);
            strike(this.seized, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.SEIZE)));
            this.push(this.seized, new Vec3(f.x * 2.2, 0.9, f.z * 2.2));
            boss.playSound(WRSounds.BOSS_SLAM.get(), 3.0F, 1.3F);
            this.shake(0.9F, 14, 24.0);
            this.seized = null;
         }
      } else if (t == 30) {
         endAttack();
         return;
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void releaseSeized(boolean stagger) {
      if (this.seized != null) {
         if (brain.outcome() != null) brain.outcome().release(seized);
         if (seized.level() == boss.level() && seized.isAlive()) push(seized, new Vec3(0.0, 0.3, 0.0));
         this.seized = null;
         hudCue = 0;
         if (stagger) {
            finishSkill(true);
            encounter.abyssalUntil[SEIZE] = Math.max(encounter.abyssalUntil[SEIZE], now + 300);
            this.startAttack(STAGGER);
         }
      }
   }

   private void tickBurrow(int t, LivingEntity target) {
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_BURROW.get(), 3.5F, 1.0F);
         this.burrowFrom = this.burrowPos = boss.position();
         burrowTo = brain.destination();
         if (burrowTo == null) { cancelAttack(); return; }
      }

      if (t < timeline.authoredLock() && t % 3 == 0) {
         this.groundDebris(16, 0.8);
      }

      if (t == timeline.authoredRelease()) {
         if (!AbyssalTerrain.burrow(boss, burrowFrom, burrowTo)) { cancelAttack(); return; }
         this.burrowed = true;
         boss.setInvisible(true);
         this.mound = new SculkMound(boss.level(), this.burrowPos);
         if (!spawn(mound)) { cancelAttack(); return; }
      }

      if (t > timeline.authoredRelease()) {
         if (target == null || !valid(target) || t > timeline.authoredActiveEnd()) { cancelAttack(); return; }
         double speed = getPhase() >= 3 ? .55 : .45;
         double progress = Math.min(1, (t - timeline.authoredRelease()) * speed / Math.max(.01, burrowFrom.distanceTo(burrowTo)));
         Vec3 previous = burrowPos;
         burrowPos = burrowFrom.lerp(burrowTo, progress);
         if (!AbyssalTerrain.burrowStep(boss, previous, burrowPos)) { cancelAttack(); return; }
         if (progress >= 1) { surfaceAt(burrowTo); return; }

         if (this.mound != null) {
            this.mound.setPos(this.burrowPos.x, this.burrowPos.y, this.burrowPos.z);
         }

         if (t % 8 == 0) {
            boss.playSound(WRSounds.BOSS_BURROW.get(), 1.5F, 1.3F);
         }
      }
   }

   private void surfaceAt(Vec3 pos) {
      if (AbyssalTerrain.floor(boss.level(), pos, 0, 0) == null || !AbyssalTerrain.fits(boss, pos)
            || !boss.level().getEntities(boss, boss.getBoundingBox().move(pos.subtract(boss.position())),
                  e -> e instanceof LivingEntity).isEmpty()) { cancelAttack(); return; }
      boss.teleportTo(pos.x, pos.y, pos.z);
      brain.commit(now, boss.position().distanceToSqr(lockedAim) <= 25);
      if (this.mound != null) {
         this.mound.discard();
         this.mound = null;
      }

      this.startAttack(EMERGE_ATTACK);
   }

   private void surfaceIfBurrowed() {
      this.burrowed = false;
      boss.setInvisible(false);
      if (this.mound != null) {
         this.mound.discard();
         this.mound = null;
      }
   }

   private void tickEmergeAttack(int t) {
      if (t == 0) {
         spawn(new LeapMarker(boss.level(), boss.position(), 3.0F, 20));
         boss.playSound(WRSounds.BOSS_BURROW.get(), 3.0F, 0.7F);
         this.shake(0.4F, 18, 24.0);
      }

      if (t < timeline.authoredLock() && t % 2 == 0) {
         this.groundDebris(18 + t * 3, 0.6 + t * 0.08);
      }

      if (t == timeline.authoredRelease()) {
         this.burrowed = false;
         boss.setInvisible(false);
         boss.playSound(WRSounds.BOSS_ERUPT.get(), 4.5F, 1.0F);
         this.shake(0.7F, 10, 26.0);
         this.groundDebris(60, 1.2);
      }

      if (t == timeline.authoredImpact()) {
         this.shake(1.4F, 22, 30.0);

         var wave = new Shockwave(boss.level(), boss, boss.position(), 6.0F, 10,
               dmg(GuardianCombatConfig.damage(GuardianAttack.BURROW) * .6));
         for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(4.5, 3.0, 4.5), this::valid)) {
            if (strike(e, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.BURROW)))) {
               wave.exclude(e);
               Vec3 away = e.position().subtract(boss.position()).normalize();
               this.push(e, new Vec3(away.x * 0.8, 1.1, away.z * 0.8));
            }
         }

         spawn(wave);
         spawn(new EchoPulse(boss.level(), boss.position().add(0.0, 0.1, 0.0), 8.0F, 16));
         this.groundDebris(80, 2.0);
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void setBeamLength(float len) {
      beamLength = len;
   }

   private void tickBeam(int t, LivingEntity target) {
      boss.getNavigation().stop();
      boss.setDeltaMovement(boss.getDeltaMovement().multiply(0.4, 1.0, 0.4));
      if (t == 0) {
         chestSound(WRSounds.BOSS_BEAM_CHARGE.get(),4.0F,0.7F);
      }
      if (t == 16) {
         this.beamSweep = sweepDirection();
         hudCue = beamSweep > 0 ? 1 : 2;
      }

      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 10.0F);
         if (target != null) {
            Vec3 to = lockedAim.add(0, 1.45, 0).subtract(this.chestPos());
            double horiz = Math.sqrt(to.x * to.x + to.z * to.z);
            float pitch = (float)(-Math.toDegrees(Mth.atan2(to.y, horiz)));
            beamPitch = Mth.clamp(pitch, -30.0F, 40.0F);
         }
      }

      if (t == timeline.authoredRelease()) {
         brain.commit(now, false);
         this.beamYaw = boss.yBodyRot - 50.0F * this.beamSweep;
         chestSound(WRSounds.BOSS_BEAM_FIRE.get(),4.0F,1.0F);
         this.shake(0.35F, 76, 30.0);
      }

      if (t >= timeline.authoredRelease() && t < timeline.authoredActiveEnd()) {
         float yaw = this.beamYaw + 100.0F * ((t - timeline.authoredRelease()) / (float)(timeline.authoredActiveEnd() - timeline.authoredRelease() - 1)) * this.beamSweep;
         boss.setYRot(yaw);
         boss.yBodyRot = yaw;
         boss.yHeadRot = yaw;
         this.sweepBeam(yaw, beamPitch, t);
      }

      if (t == timeline.authoredActiveEnd()) {
         this.setBeamLength(0.0F);
      }

      if (t >= timeline.authoredEnd()) {
         this.finishBigAttack(BEAM, 1.0F);
      }
   }

   private Vec3 beamEnd(Vec3 from, float yaw, float pitch) {
      Vec3 dir = beamDirection(yaw,pitch);
      Vec3 maxEnd = from.add(dir.scale(26.0));
      if (!AbyssalTerrain.loaded(boss.level(), new AABB(from, maxEnd))) {
         double safe = 0;
         for (double step = 1; step <= 26 && AbyssalTerrain.loaded(boss.level(), new AABB(from, from.add(dir.scale(step)))); step++) safe = step;
         if (safe == 0) return from;
         maxEnd = from.add(dir.scale(safe));
      }
      HitResult hit = boss.level().clip(new ClipContext(from, maxEnd, Block.COLLIDER, Fluid.NONE, boss));
      return hit.getType() == Type.MISS ? maxEnd : hit.getLocation();
   }

   private void sweepBeam(float yaw, float pitch, int t) {
      Vec3 dir = beamDirection(yaw,pitch), from = chestPos();
      Vec3 end = beamEnd(from,yaw,pitch);
      setBeamLength((float)from.distanceTo(end));
      if (t % 3 == 0) {
         for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(1.5), this::valid)) {
            Vec3 center = e.getBoundingBox().getCenter();
            if (distanceToSegment(center, from, end) < GuardianAttack.SOUL_BEAM.beamRadius()
               && AbyssalTerrain.clear(boss,from,center)
               && center.subtract(from).dot(dir) <= beamLength
               && strike(e, boss.damageSources().sonicBoom(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.SOUL_BEAM)))) {
               this.bigHit = true;
            }
         }
      }

      if (t % 4 == 0 && boss.level() instanceof ServerLevel server) {
         server.sendParticles(WRParticles.SOUL_WISP.get(), end.x, end.y, end.z, 3, 0.3, 0.3, 0.3, 0.03);
      }
   }

   public static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
      Vec3 ab = b.subtract(a);
      double len = ab.lengthSqr();
      if (len < 1.0E-6) {
         return p.distanceTo(a);
      }

      double k = Mth.clamp(p.subtract(a).dot(ab) / len, 0.0, 1.0);
      return p.distanceTo(a.add(ab.scale(k)));
   }

   private void tickStagger(int t) {
      boss.getNavigation().stop();
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_HURT.get(), 3.0F, 0.6F);
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void tickLeap(int t, LivingEntity target) {
      if (t < timeline.authoredLock()) {
         this.faceTarget(target, 20.0F);
      }

      if (t == 0) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 3.0F, 1.3F);
         this.leapFrom = boss.position();
         leapTo = brain.destination();
         if (leapTo == null || !AbyssalTerrain.leap(boss, leapTo)) { cancelAttack(); return; }
         if (!spawn(new LeapMarker(boss.level(), leapTo, 4.5F, timeline.impact()+6))) { cancelAttack(); return; }
      }

      if (t == timeline.authoredRelease()) {
         if (boss.position().distanceToSqr(leapFrom) > .64 || !AbyssalTerrain.leap(boss, leapTo)) { cancelAttack(); return; }
         leapFrom = boss.position();
         boss.setNoGravity(true);
         boss.playSound(WRSounds.BOSS_LEAP.get(), 4.0F, 1.0F);
         this.groundDebris(30, 1.0);
         this.shake(0.5F, 8, 20.0);
      }

      if (t >= timeline.authoredRelease() && t < timeline.authoredImpact()) {
         Vec3 want = AbyssalTerrain.arc(leapFrom, leapTo, t - timeline.authoredRelease());
         if (boss.position().distanceToSqr(want) > 10 || !AbyssalTerrain.sweep(boss, boss.position(), want)
               || AbyssalTerrain.floor(boss.level(), leapTo, 0, 0) == null) { cancelAttack(); return; }
         boss.fallDistance = 0;
         boss.setDeltaMovement(want.subtract(boss.position()));
         boss.hasImpulse = true;
      }

      if (t >= timeline.authoredImpact() - 1) boss.setNoGravity(false);
      if (t >= timeline.authoredEnd() && !boss.onGround()) {
         endAttack();
         return;
      }
      if (t >= timeline.authoredImpact() && boss.onGround()) {
         if (boss.position().distanceToSqr(leapTo) > 4) { cancelAttack(); return; }
         brain.commit(now, boss.position().distanceToSqr(lockedAim) <= 25);
         boss.setDeltaMovement(Vec3.ZERO);
         this.startAttack(LEAP_LAND);
      }
   }

   private void tickLeapLand(int t) {
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_LAND.get(), 5.0F, 1.0F);
         if (boss.level() instanceof ServerLevel level)
            GuardianImpact.send(level, boss, start, GuardianImpact.Cue.SCULK_LANDING, boss.position(), Vec3.ZERO);
         this.shake(1.7F, 30, 36.0);

         var wave = new Shockwave(boss.level(), boss, boss.position(), 7.5F, 12,
               dmg(GuardianCombatConfig.damage(GuardianAttack.LEAP)));
         for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(4.5, 2.5, 4.5), this::valid)) {
            if (strike(e, boss.damageSources().mobAttack(boss), this.dmg(GuardianCombatConfig.damage(GuardianAttack.LEAP)))) {
               wave.exclude(e);
               Vec3 away = e.position().subtract(boss.position()).normalize();
               this.push(e, new Vec3(away.x * 1.2, 0.9, away.z * 1.2));
               this.bigHit = true;
            }
         }

         spawn(wave);
         spawn(new EchoPulse(boss.level(), boss.position().add(0.0, 0.1, 0.0), 10.0F, 18));
         this.groundDebris(60, 2.0);
      }

      if (t >= timeline.authoredEnd()) {
         this.finishBigAttack(LEAP, 0.5F);
      }
   }

   private int totemsAlive() {
      int count = 0;
      for (var e : children) if (e instanceof ShriekerTotem && e.isAlive()) count++;
      return count;
   }

   private void tickTotems(int t, LivingEntity target) {
      this.faceTarget(target, 8.0F);
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 3.5F, 0.7F);
      }

      if (t == timeline.authoredRelease() && boss.level() instanceof ServerLevel server) {
         boss.playSound(WRSounds.BOSS_SLAM.get(), 3.0F, 1.2F);
         this.shake(0.8F, 14, 24.0);
         int want = Math.max(0, 3 - this.totemsAlive());

         for (int i = 0; i < want; i++) {
            Vec3 at = AbyssalSquad.site(boss, lockedAim, i);
            if (at == null) continue;
            ShriekerTotem totem = WREntities.SHRIEKER_TOTEM.get().create(server);
            if (totem == null) continue;
            totem.moveTo(at.x, at.y, at.z, boss.getRandom().nextFloat() * 360, 0);
            if (!AbyssalTerrain.safeSpawn(totem, boss)) continue;
            totem.setup(boss, dmg(GuardianCombatConfig.damage(GuardianAttack.SHRIEKER)), totemsAlive() * 23);
            if (spawn(totem)) {
               hudCue++;
               brain.commit(now, false);
            }
         }
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void tickHarvest(int t, LivingEntity target) {
      this.faceTarget(target, 6.0F);
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_BEAM_CHARGE.get(), 3.0F, 1.3F);
         this.orbs.clear();
      }

      if (t == timeline.authoredRelease()) {
         int n = this.getPhase() >= 3 ? 8 : 6;

         for (int i = 0; i < n; i++) {
            SoulOrb orb = new SoulOrb(boss.level(), boss, i, n, this.dmg(GuardianCombatConfig.damage(GuardianAttack.HARVEST)));
            if (spawn(orb)) orbs.add(orb);
         }

         hudCue = orbs.size();
         this.spawnEchoPulse(5.0F, 10);
      }

      if (t >= timeline.authoredImpact() && t < timeline.authoredActiveEnd() && (t - timeline.authoredImpact()) % 5 == 0) {
         launchOrb(24);
      }

      if (t >= timeline.authoredEnd()) {
         for (SoulOrb orb : this.orbs) {
            if (!orb.isRemoved() && !orb.isLaunched()) {
               orb.discard();
            }
         }

         this.orbs.clear();
         endAttack();
      }
   }

   private void tickGrasp(int t, LivingEntity target) {
      this.faceTarget(target, 10.0F);
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_BURROW.get(), 3.0F, 0.8F);
      }

      if (t == timeline.authoredRelease()) {
         this.graspPoints.clear();
         this.shake(0.6F, 10, 22.0);

         for (Player p : contacts(22)) {
            if (encounter.abyssalControls.immune(p.getUUID(), now)) continue;
            Vec3 point = p == target ? lockedAim : brain.known(p, GRASP, now);
            if (point == null) continue;
            Vec3 first = AbyssalTerrain.floor(boss.level(), point, 1, 2);
            if (first == null) continue;
            graspPoints.add(first);
            if (getPhase() >= 3) {
               var profile = brain.senses.memory.get(p.getUUID());
               var direction = profile == null ? Vec3.ZERO : profile.velocity.multiply(1, 0, 1);
               if (direction.lengthSqr() < .002) direction = first.subtract(boss.position()).multiply(1,0,1);
               Vec3 ahead = AbyssalTerrain.floor(boss.level(), first.add(direction.normalize().scale(2.3)), 1, 2);
               if (ahead != null) graspPoints.add(ahead);
            }
         }

         for (Vec3 pt : this.graspPoints) {
            if (spawn(new LeapMarker(boss.level(), pt, 1.7F, 24))) hudCue |= 1;
         }
      }

      if (t == timeline.authoredImpact()) {
         for (Vec3 pt : this.graspPoints) {
            if (AbyssalTerrain.floor(boss.level(), pt, 0, 0) == null) continue;
            if (spawn(new SculkHand(boss.level(), pt, dmg(GuardianCombatConfig.damage(GuardianAttack.GRASP))))) {
               hudCue |= 2;
               brain.commit(now, false);
            }
         }

         this.shake(0.5F, 8, 22.0);
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private static Vec3 horizontal(Vec3 from, Vec3 to) {
      return to.subtract(from).multiply(1,0,1).normalize();
   }

   private void tickRend(int t, LivingEntity target) {
      if (t == 0) {
         reverseRend = false;
         boss.playSound(WRSounds.BOSS_SONIC_CHARGE.get(),2.5F,.75F);
      }
      if (t < timeline.authoredLock()) faceTarget(target,14);
      if (t == 5 && boss.position().distanceToSqr(lockedAim) > 25)
         lunge(horizontal(boss.position(),lockedAim),.67,.12);
      if (t == timeline.authoredRelease()) rend(false);
      if (t == 28 && getPhase() == 3 && target instanceof Player p && brain.contact(p,now) != null
            && brain.outcome() != null && brain.outcome().damage == 0
            && lockedAim.distanceToSqr(boss.position()) < 100) {
         reverseRend = true;
         facingLocked = false;
         lockedAim = brain.aim(REND,now,realAge);
         hudCue = 2;
         boss.playSound(WRSounds.BOSS_SONIC_CHARGE.get(),2,.9F);
      }
      if (reverseRend && t > 28 && t < AbyssalTiming.pulse(REND,getPhase(),1)) faceTarget(target,12);
      if (reverseRend && t == AbyssalTiming.pulse(REND,getPhase(),1)) rend(true);
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private void rend(boolean reverse) {
      float raw = tunedDamage() * (reverse ? .55F : 1);
      Vec3 dir = Vec3.directionFromRotation(0,boss.yBodyRot);
      Vec3 side = new Vec3(-dir.z,0,dir.x);
      Vec3 hand = forward(1.25).add(side.scale(reverse ? -.75 : .75)).add(0,1.55,0);
      for (int lane = -1; lane <= 1; lane++) {
         Vec3 ray = dir.yRot(lane * .76F);
         if (AbyssalTerrain.clear(boss,chestPos(),hand) && AbyssalTerrain.clear(boss,hand,hand.add(ray)))
            spawn(new SonicWave(boss.level(),boss,hand,ray,raw).blade());
      }
      meleeArc(4.1,.5,GuardianCombatConfig.damage(CLIPS[state]) * (reverse ? .55 : 1),.65);
      boss.playSound(WRSounds.BOSS_ATTACK.get(),3,reverse ? 1.25F : .66F);
      shake(.4F,8,20);
      hudCue = reverse ? 3 : 1;
   }

   private void tickFissure(int t, LivingEntity target) {
      if (t == 0) boss.playSound(WRSounds.BOSS_SLAM.get(),2,.58F);
      if (t < timeline.authoredLock()) faceTarget(target,10);
      if (t == timeline.authoredRelease()) {
         Vec3 center = AbyssalTerrain.floor(boss.level(),forward(2),1,2);
         if (center == null) { cancelAttack(); return; }
         int count = getPhase() == 3 && contacts(20).size() >= 3 ? 5 : 3;
         fissure = new Vec3[count];
         java.util.Arrays.fill(fissure,center);
         wave(center,3,9,tunedDamage());
         boss.playSound(WRSounds.BOSS_SLAM.get(),4,.8F);
         shake(.8F,16,24);
         hudCue = count;
      }
      int age = t - timeline.authoredRelease();
      if (age >= 0 && age <= 21 && age % 3 == 0) {
         Vec3 dir = Vec3.directionFromRotation(0,lockedYaw);
         for (int i = 0; i < fissure.length; i++) {
            Vec3 from = fissure[i];
            if (from == null) continue;
            Vec3 step = dir.yRot((float)Math.toRadians((i - fissure.length/2)*25)).scale(2.1);
            Vec3 floor = AbyssalTerrain.surface(boss,from,from.add(step));
            fissure[i] = floor;
            if (floor != null && spawnSpike(floor,6,tunedDamage()) && boss.level() instanceof ServerLevel level)
               GuardianImpact.send(level, boss, start, GuardianImpact.Cue.SCULK_FISSURE, floor, boss.getLookAngle());
         }
      }
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private void tickBarrage(int t, LivingEntity target) {
      int interval = AbyssalTiming.barrageInterval(getPhase());
      int first = timeline.authoredRelease();
      int slot = Math.max(0,(t - first + interval - 1)/interval);
      int beat = slot < AbyssalTiming.barrageShots(getPhase()) ? AbyssalTiming.pulse(BARRAGE,getPhase(),slot) : -1;
      if (t == 0 || slot < AbyssalTiming.barrageShots(getPhase()) && t == beat - 7)
         chestSound(WRSounds.BOSS_SONIC_CHARGE.get(),2.8F,.92F+.08F*slot);
      if (slot < AbyssalTiming.barrageShots(getPhase()) && t < beat - 5) {
         if (target instanceof Player player && brain.contact(player,now) != null) {
            Vec3 at = brain.aim(BARRAGE,now,Math.max(0, first - (beat - t)));
            lockedAim = at;
            faceTarget(target,7);
         }
      }
      if (slot < AbyssalTiming.barrageShots(getPhase()) && t == beat - 5) {
         var p = target instanceof Player player ? brain.contact(player,now) : null;
         Vec3 origin = chestPos();
         Vec3 aim = p == null ? null : p.forecast(5 + origin.distanceTo(p.last)/1.1,getPhase(),now,WRConfig.prediction.get()).add(0,1.45,0);
         sonicLocked = aim != null && AbyssalTerrain.sonic(boss,origin,aim);
         if (sonicLocked) {
            Vec3 desired = aim.subtract(origin).normalize();
            float yaw = yawTo(origin,aim);
            float turn = Mth.approachDegrees(boss.getYRot(),yaw,10);
            float pitch = (float)-Math.toDegrees(Math.atan2(desired.y,desired.horizontalDistance()));
            sonicDir = Vec3.directionFromRotation(pitch,turn);
            boss.setYRot(turn);
            boss.yBodyRot = boss.yHeadRot = turn;
         }
      }
      if (t >= first && (t - first) % interval == 0 && (t-first)/interval < AbyssalTiming.barrageShots(getPhase()) && sonicLocked) {
         if (fireSonicWave(sonicDir,tunedDamage())) {
            hudCue |= 1 << (t-first)/interval;
            brain.commit(now,false);
            chestSound(WRSounds.BOSS_SONIC_BOOM.get(),3,1.08F);
         }
      }
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private void tickEnclosure(int t, LivingEntity target) {
      if (t == 0) {
         enclosure = AbyssalTerrain.enclosure(boss,lockedAim);
         if (enclosure == null) { cancelAttack(); return; }
         spawn(new LeapMarker(boss.level(),enclosure.center(),6,106).enclosure(enclosure.gaps()));
         boss.playSound(WRSounds.BOSS_SPIKES.get(),3,.65F);
      }
      if (t < timeline.authoredLock()) faceTarget(target,8);
      if (t == timeline.authoredRelease()) {
         var safe = AbyssalTerrain.enclosure(boss,enclosure.center());
         if (safe == null || safe.gaps() != enclosure.gaps()) { cancelAttack(); return; }
         for (int i = 0; i < 16; i++) if (!enclosure.gap(i)) {
            Vec3 edge = AbyssalTerrain.surface(boss,enclosure.center(),enclosure.point(i,6));
            if (edge != null) spawnSpike(edge,7 + (i % 4)*4,tunedDamage());
         }
         hudCue = 1;
      }
      if (t >= 42 && t < 100 && (t-42)%16 == 0) {
         for (Player player : contacts(22)) {
            var p = brain.contact(player,now);
            if (p == null || now - p.vibration > 10 || p.velocity.horizontalDistanceSqr() < .03
                  || encounter.abyssalControls.immune(p.id,now)) continue;
            Vec3 point = p.forecast(8,getPhase(),now,WRConfig.prediction.get());
            if (point.distanceToSqr(enclosure.center()) > 14) continue;
            Vec3 ground = AbyssalTerrain.floor(boss.level(),point,1,1);
            if (ground != null && spawn(new SculkHand(boss.level(),ground,tunedDamage()*.34F).warn(8))) {
               spawn(new LeapMarker(boss.level(),ground,1.55F,8));
               hudCue++;
               break;
            }
         }
      }
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private boolean validTotem(ShriekerTotem totem) {
      return totem.linkedTo(boss) && totem.distanceToSqr(boss) <= 28*28
            && totem.getPersistentData().getLong(GuardianCombat.ENCOUNTER) == encounter.started
            && AbyssalTerrain.loaded(boss.level(),totem.getBoundingBox())
            && AbyssalTerrain.floor(boss.level(),totem.position(),0,1) != null;
   }

   private int usableTotems() {
      int count = 0;
      for (var child : children) if (child instanceof ShriekerTotem totem && validTotem(totem)) count++;
      return count;
   }

   private void tickCascade(int t, LivingEntity target) {
      if (t == 0) {
         for (var child : children)
            if (child instanceof ShriekerTotem totem && validTotem(totem) && linkedTotems.size() < 3)
               linkedTotems.add(totem);
         if (linkedTotems.size() < 2) { cancelAttack(); return; }
         linkedTotems.forEach(totem -> totem.reserveCascade(now + timeline.duration()));
         boss.playSound(WRSounds.BOSS_BEAM_CHARGE.get(),3,.7F);
      }
      if (t < 20) faceTarget(target,6);
      for (int i = 0; i < linkedTotems.size(); i++) {
         int release = AbyssalTiming.pulse(CASCADE,getPhase(),i);
         var totem = linkedTotems.get(i);
         if (!validTotem(totem) || !AbyssalTerrain.clear(boss,chestPos(),totem.position().add(0,1.1,0))) {
            if (linkTo.distanceToSqr(totem.position().add(0,1.1,0)) < .1) linkUntil = 0;
            continue;
         }
         if (t == release - 10) {
            totem.cascadeCharge();
            spawn(new LeapMarker(boss.level(),totem.position(),8,15));
         }
         if (t >= release - 10 && t <= release) {
            linkFrom = chestPos();
            linkTo = totem.position().add(0,1.1,0);
            linkUntil = now + 2;
         }
         if (t == release) {
            wave(totem.position(),8,16,tunedDamage());
            totem.playSound(WRSounds.BOSS_SONIC_BOOM.get(),3,.7F);
            hudCue |= 1 << i;
         }
      }
      if (t == AbyssalTiming.pulse(CASCADE,getPhase(),3) && hudCue != 0) {
         wave(forward(2.6),8,16,tunedDamage());
         boss.playSound(WRSounds.BOSS_SLAM.get(),4,.79F);
         shake(.9F,14,26);
      }
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private void tickHeart(int t) {
      boss.setDeltaMovement(boss.getDeltaMovement().multiply(.2,1,.2));
      if (t < 70 && t % (t < 30 ? 10 : 6) == 0) {
         boss.playSound(WRSounds.BOSS_HEARTBEAT.get(),3.5F,.55F+t*.012F);
         GuardianAppearance.heartbeat(boss);
      }
      if (t == 30) {
         orbs.clear();
         for (int i = 0; i < 8; i++) {
            var orb = new SoulOrb(boss.level(),boss,i,8,tunedDamage()*.48F);
            if (spawn(orb)) orbs.add(orb);
         }
         for (int radius : new int[]{9,16,24}) spawn(new LeapMarker(boss.level(),boss.position(),radius,53 + radius));
         hudCue = 1;
      }
      int first = AbyssalTiming.pulse(HEART,getPhase(),0);
      if (t >= first && t <= AbyssalTiming.pulse(HEART,getPhase(),2) && (t-first)%15 == 0) {
         int ring = (t-first)/15;
         int radius = ring == 0 ? 9 : ring == 1 ? 16 : 24;
         wave(boss.position(),radius,18,tunedDamage());
         chestSound(WRSounds.BOSS_ROAR.get(),4,.72F+ring*.13F);
         shake(1.1F,15,36);
         hudCue = 2 + ring;
         for (int i = 0; i < 8; i++) {
            double angle = Math.TAU * i / 8 + ring*.24;
            Vec3 at = boss.position().add(Math.cos(angle)*radius*.68,0,Math.sin(angle)*radius*.68);
            Vec3 ground = AbyssalTerrain.surface(boss,boss.position(),at);
            if (ground != null) spawnSpike(ground,9 + i%3*3,tunedDamage()*.5F);
         }
      }
      if (t >= 73 && t <= 110 && (t-73)%5 == 0) launchOrb(24);
      if (t == 120) {
         hudCue = 5;
         orbs.forEach(Entity::discard);
         orbs.clear();
         boss.playSound(WRSounds.BOSS_HURT.get(),4,.71F);
      }
      if (t >= timeline.authoredEnd()) endAttack();
   }

   private void wave(Vec3 point, float radius, int duration, float damage) {
      Vec3 center = AbyssalTerrain.floor(boss.level(),point,1,2);
      if (center == null) return;
      if (spawn(new Shockwave(boss.level(),boss,center,radius,duration,damage))) {
         brain.commit(now,false);
         spawn(new EchoPulse(boss.level(),center.add(0,.07,0),radius,duration));
      }
   }

   private void launchOrb(double range) {
      for (var orb : orbs) {
         if (orb.isRemoved() || orb.isLaunched()) continue;
         Player best = null;
         Vec3 aim = null;
         double value = -Double.MAX_VALUE;
         for (Player candidate : contacts(range)) {
            var p = brain.contact(candidate,now);
            Vec3 point = brain.signal(candidate,orb.position(),now);
            if (p == null || point == null || state == HEART && now - p.vibration > 14) continue;
            int assigned = orbAssignments.getOrDefault(p.id,0);
            double score = p.threat*.22 + p.certainty(now)*8 - point.distanceTo(orb.position())*.45 - assigned*11;
            if (assigned > 0 && candidate.getHealth() + candidate.getAbsorptionAmount()
                  <= assigned * tunedDamage() * (state == HEART ? .26 : .65)) continue;
            if (score <= value || !AbyssalTerrain.clear(orb,orb.position(),point.add(0,1.45,0))) continue;
            best = candidate;
            aim = point.add(0,1.45,0);
            value = score;
         }
         if (best != null) {
            orb.launch(best,aim);
            orbAssignments.merge(best.getUUID(),1,Integer::sum);
            if (orb.outcome != null) orb.outcome.waitFor(now+62);
            brain.commit(now,false);
         }
         return;
      }
   }

   private float sweepDirection() {
      Vec3 anchor = chestPos();
      double lateral = 0;
      for (var player : contacts(26)) {
         var p = brain.contact(player,now);
         if (p == null) continue;
         float angle = Mth.wrapDegrees(yawTo(anchor,p.last) - boss.yBodyRot);
         float lead = Mth.wrapDegrees(yawTo(anchor,p.forecast(15,3,now,WRConfig.prediction.get())) - boss.yBodyRot);
         lateral += Math.clamp(angle - (lead - angle)*2,-50,50) * p.confidence;
      }
      return lateral <= 0 ? 1 : -1;
   }

   private static float yawTo(Vec3 origin, Vec3 point) {
      return (float)Math.toDegrees(Math.atan2(point.z-origin.z,point.x-origin.x))-90;
   }

   private void tickPhaseRoar(int t) {
      boss.getNavigation().stop();
      if (t == 0) {
         boss.playSound(WRSounds.BOSS_PHASE_CHANGE.get(), 4.0F, 1.0F);
      }

      if (t == timeline.authoredRelease()) {
         boss.playSound(WRSounds.BOSS_ROAR.get(), 4.0F, 0.75F);
         this.shake(1.1F, 30, 40.0);
         this.spawnEchoPulse(12.0F, 14);

         for (Player p : this.nearbyPlayers(9.0)) {
            Vec3 away = p.position().subtract(boss.position()).normalize();
            this.push(p, new Vec3(away.x * 1.6, 0.5, away.z * 1.6));
            p.addEffect(new MobEffectInstance(WREffects.SCULK_DAZE, 100, 0));
         }
      }

      if (t == timeline.authoredActiveEnd() - 1) {
         this.summonMinions();
      }

      if (t >= timeline.authoredEnd()) {
         endAttack();
      }
   }

   private void summonMinions() {
      if (WRConfig.enableMinions.get() && this.getPhase() >= 2 && boss.level() instanceof ServerLevel server) {
         int livingSpawns = 0;
         for (var e : children) if (e instanceof SculkSpawn && e.isAlive()) livingSpawns++;
         int toSpawn = Math.min(WRConfig.minionsPerSummon.get(), WRConfig.maxMinions.get() - livingSpawns);
         if (toSpawn > 0) {
            boss.playSound(WRSounds.BOSS_SUMMON.get(), 4.0F, 1.0F);
         }

         for (int i = 0; i < toSpawn; i++) {
            SculkSpawn minion = (SculkSpawn)(WREntities.SCULK_SPAWN.get()).create(server);
            if (minion != null) {
               boolean placed = false;
               for (int attempt = 0; attempt < 8; attempt++) {
                  double a = boss.getRandom().nextDouble() * Math.PI * 2;
                  double d = 2.5 + boss.getRandom().nextDouble() * 2.5;
                  Vec3 at = AbyssalTerrain.floor(server, boss.position().add(Math.cos(a)*d,0,Math.sin(a)*d), 1, 2);
                  if (at == null) continue;
                  minion.moveTo(at.x, at.y, at.z, boss.getRandom().nextFloat() * 360, 0);
                  if (AbyssalTerrain.safeSpawn(minion, boss)) { placed = true; break; }
               }
               if (!placed) continue;
               minion.setOwner(boss);
               net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(minion, server,
                     server.getCurrentDifficultyAt(minion.blockPosition()), MobSpawnType.MOB_SUMMONED, null);
               spawn(minion);
            }
         }
      }
   }

}
