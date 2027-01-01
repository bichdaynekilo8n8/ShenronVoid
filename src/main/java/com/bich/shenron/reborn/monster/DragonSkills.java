package com.bich.shenron.reborn.monster;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.BetterEnderDragon;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import com.bich.shenron.world.fracture.GuardianImpact;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import com.bich.shenron.reborn.monster.ai.*;
import com.bich.shenron.reborn.monster.ai.State.Result;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class DragonSkills {
   public static final String FIREBALL = "attack_fireball";
   public static final String WING_BUFFET = "wing_buffet";
   public static final String TAIL_SWEEP = "tail_sweep";
   public static final String RAPT = "rapt";
   public static final String FRACAS = "fracas";
   public static final String WING_GALE = "wing_gale";
   public static final String PLASMA_BARRAGE = "plasma_barrage";
   public static final String CRYSTAL_LASER = "crystal_laser";
   static final int ETERNITY_EXHAUSTION = 72;
   private static final Action[] SHOWCASE_ORDER = {Action.GALE, Action.RAPT, Action.PLASMA, Action.LASER,
         Action.FRACAS, Action.BUFFET, Action.SWEEP, Action.VOID_STRAFING_RUN, Action.ECLIPSE_DIVE,
         Action.CRYSTAL_RESONANCE, Action.VOID_CYCLONE, Action.ABYSSAL_SWEEP, Action.PREDATORS_FEINT,
         Action.ETERNITY_CROSS, Action.FALL_OF_ETERNITY};

   private DragonSkills() {}

   public static void tick(EnderDragon dragon, ServerLevel level) {
      if (!BetterEnderDragon.active(dragon)) {
         cleanup(dragon);
         return;
      }
      ServerData data = ServerData.of(dragon);
      long now = level.getGameTime();
      if (DragonPhase2.dying(dragon) || dragon.isNoAi()) {
         cleanup(dragon);
         return;
      }
      if (!dragon.getData(BEDAttachments.FLYING)) dragon.setData(BEDAttachments.FLYING,true);
      if (DragonPhase2.tick(dragon, level, data, now)) return;
      if (!dragon.isAlive() || dragon.isRemoved()) { cleanup(dragon); return; }
      var ai = data.ai;
      ai.beginTick(dragon, level, now, data.orb == null ? null : data.orb.center());
      try {
         var phases = dragon.getPhaseManager();
         var current = phases.getCurrentPhase().getPhase();
         Skill skill = data.dragonSkill;
         // Accept an externally started vanilla charge, including the last few ticks after handoff.
         if (skill == null && (current == EnderDragonPhase.CHARGING_PLAYER || data.bite.active(now))
               && BEDConfig.on(BEDConfig.DRAGON_CHARGE_BITE)) {
            if (data.bite.beginTick(now, current == EnderDragonPhase.CHARGING_PLAYER,
                  current == EnderDragonPhase.HOLDING_PATTERN, dragon.head.position()))
               MonsterStates.play(dragon, Action.BITE.key, now);
            if (data.bite.active(now)) {
               if (current == EnderDragonPhase.CHARGING_PLAYER) phases.setPhase(EnderDragonPhase.HOLDING_PATTERN);
               return;
            }
         }
         if (skill != null) {
            Result result = current == skill.phase ? skill.tick(dragon, level, now) : Result.INTERRUPTED;
            if (result != Result.RUNNING) finish(dragon, level, data, now, result);
            return;
         }

         boolean ground = data.groundUntil >= 0 && phases.getCurrentPhase().isSitting();
         if (!ground) data.groundUntil = -1;
         if (ground && (now >= data.groundUntil || now >= data.exhaustedUntil && ai.takeoff() || !ai.flight.supported(dragon))
               && ai.flight.beginTakeoff(dragon)) {
            data.groundUntil = -1;
            data.takeoffUntil = now + 20;
            ai.leaveGround(now);
            phases.setPhase(EnderDragonPhase.TAKEOFF);
            ground = false;
         }
         if (now < data.takeoffUntil) {
            ai.flight.lift(dragon,now,BEDConfig.INTELLIGENCE.speed());
            return;
         }
         if (!ground && current != EnderDragonPhase.HOLDING_PATTERN) phases.setPhase(EnderDragonPhase.HOLDING_PATTERN);
         if (now<data.exhaustedUntil) {
            var marker=dragon.getExistingDataOrNull(BEDAttachments.STATE);
            if (marker==null || !marker.action().equals("eternity_exhausted"))
               MonsterStates.play(dragon,"eternity_exhausted",data.exhaustedUntil-ETERNITY_EXHAUSTION);
            if (ground) FlightController.stop(dragon);
            else ai.maneuver(dragon,level,now,false);
            return;
         }
         if (ai.due(now)) {
            ServerPlayer p = ai.select(dragon, level, now, ground);
            if (p != null && data.ready("dragon_skill", now) && ai.within(dragon, p)) {
               Frame frame = new Frame(dragon);
               Action choice = showcase() ? showcaseNext(dragon, level, data, p, ground)
                     : ai.choose(dragon, p, now, ground, WingBuffet.inZone(frame,p), TailSweep.inZone(frame,p),
                           Rapt.canTarget(level,p), a -> enabled(a, dragon));
               if (choice != null) {
                  data.dragonSkill = create(choice, dragon, p);
                  Result result = data.dragonSkill.tick(dragon, level, now);
                  if (result != Result.RUNNING) finish(dragon, level, data, now, result);
                  return;
               }
            }
         }
         ai.maneuver(dragon, level, now, ground);
      } finally {
         ai.flight.settle(dragon);
         ai.endTick(dragon, level, now, data.dragonSkill == null ? null : data.dragonSkill.target);
      }
   }

   private static Skill create(Action a, EnderDragon dragon, ServerPlayer p) {
      var phase = dragon.getPhaseManager().getCurrentPhase().getPhase();
      return switch (a) {
         case FIREBALL -> new Fireball(p, phase);
         case BITE -> new Bite(p, phase);
         case BUFFET -> new WingBuffet(p, phase);
         case SWEEP -> new TailSweep(p, phase);
         case RAPT -> new Rapt(p);
         case FRACAS -> new Fracas(p);
         case GALE -> new WingGale(p);
         case LASER -> new CrystalLaser(p);
         case PLASMA -> new PlasmaBarrage(p);
         case VOID_STRAFING_RUN, ECLIPSE_DIVE, CRYSTAL_RESONANCE, VOID_CYCLONE, ABYSSAL_SWEEP,
              PREDATORS_FEINT, ETERNITY_CROSS, FALL_OF_ETERNITY -> new DragonTactics(a,p);
         default -> throw new IllegalArgumentException(a.key);
      };
   }

   private static boolean enabled(Action a, EnderDragon dragon) {
      int phase=DragonPhase3.phase(dragon);
      if (phase<a.minPhase || !BEDConfig.INTELLIGENCE.enabled(a)) return false;
      if (a.maneuver()) {
         var data=ServerData.of(dragon);
         boolean committed=data.dragonSkill!=null && data.dragonSkill.kind==a && data.dragonSkill.start>=0;
         if (a==Action.FALL_OF_ETERNITY)
            return committed || dragon.getHealth()<=dragon.getMaxHealth()*.20 && !data.ultimateUsed;
         if (!committed && (a==Action.CRYSTAL_RESONANCE || a==Action.ETERNITY_CROSS) && dragon.level() instanceof ServerLevel level
               && com.bich.shenron.reborn.world.EternityArena.get(level).alive() < (a==Action.ETERNITY_CROSS ? 4 : 2)) return false;
         return true;
      }
      return switch (a) {
         case FIREBALL -> true;
         case BITE -> BEDConfig.on(BEDConfig.DRAGON_CHARGE_BITE);
         case BUFFET -> BEDConfig.on(BEDConfig.DRAGON_WING_BUFFET);
         case SWEEP -> BEDConfig.on(BEDConfig.DRAGON_TAIL_SWEEP);
         case RAPT -> BEDConfig.on(BEDConfig.DRAGON_RAPT);
         case FRACAS -> BEDConfig.on(BEDConfig.DRAGON_FRACAS);
         case GALE -> BEDConfig.on(BEDConfig.DRAGON_WING_GALE);
         case LASER -> BEDConfig.on(BEDConfig.DRAGON_LASER) && CrystalLaser.allowed(dragon);
         case PLASMA -> BEDConfig.on(BEDConfig.DRAGON_PLASMA);
         default -> false;
      };
   }

   private static boolean showcase() { return BEDConfig.on(BEDConfig.DRAGON_SHOWCASE); }

   private static Action showcaseNext(EnderDragon dragon, ServerLevel level, ServerData data, ServerPlayer p, boolean ground) {
      for (int i=0; i<SHOWCASE_ORDER.length; i++) {
         var a = SHOWCASE_ORDER[data.showcaseIndex];
         data.showcaseIndex = (data.showcaseIndex+1) % SHOWCASE_ORDER.length;
         if (!enabled(a,dragon) || a.melee() != ground || a == Action.RAPT && !Rapt.canTarget(level,p)) continue;
         return a;
      }
      return null;
   }

   static void interrupt(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      if (data.dragonSkill != null) finish(dragon, level, data, now, Result.INTERRUPTED);
      if (data.bite.active(now)) MonsterStates.play(dragon, "", now);
      data.bite.reset();
      data.groundUntil = -1;
      data.takeoffUntil = 0;
      data.ai.suspend(now);
      if (dragon.hasData(BEDAttachments.FLIGHT) && !FlightCue.NONE.equals(dragon.getData(BEDAttachments.FLIGHT)))
         dragon.setData(BEDAttachments.FLIGHT, FlightCue.NONE);
      Holds.releaseBy(dragon);
      FlightController.stop(dragon);
      if (data.orb != null) data.orb.cancelCharge();
      if (dragon.hasData(BEDAttachments.LASER)) dragon.setData(BEDAttachments.LASER, Laser.NONE);
      if (dragon.hasData(BEDAttachments.CAST)) dragon.setData(BEDAttachments.CAST,DragonCast.NONE);
   }

   public static void cleanup(EnderDragon dragon) {
      if (!dragon.hasData(BEDAttachments.SERVER) || !(dragon.level() instanceof ServerLevel level)) return;
      if (dragon.hasData(BEDAttachments.FLYING) && dragon.getData(BEDAttachments.FLYING)) {
         dragon.setData(BEDAttachments.FLYING,false);
         dragon.setXRot(0);
      }
      var data = ServerData.of(dragon);
      if (data.ai.dormant() && data.dragonSkill == null && data.orb == null && !data.bite.active(level.getGameTime())) return;
      interrupt(dragon, level, data, level.getGameTime());
      if (data.orb != null) DragonOrb.recall(dragon, data);
      data.ai = new Controller(data.readyAt);
      data.rainCredit = 0;
      data.rainStarted = false;
      data.crystalQueue.clear();
   }

   private static void finish(EnderDragon dragon, ServerLevel level, ServerData data, long now, Result result) {
      Skill skill = data.dragonSkill;
      data.dragonSkill = null;
      skill.release(dragon);
      data.bite.reset();
      if (!dragon.getPhaseManager().getCurrentPhase().isSitting()) data.ai.flight.handoff();
      data.ai.finished(skill.kind, skill.target, now, result, skill.reason, skill.hit, skill.deployed);
      if (result == Result.COMPLETED) {
         if (skill.nextPhase() != dragon.getPhaseManager().getCurrentPhase().getPhase())
            dragon.getPhaseManager().setPhase(skill.nextPhase());
         skill.onEnd(data, now);
         debug(level, "done", skill.kind.key);
      } else {
         MonsterStates.play(dragon, "", now);
         debug(level, "interrupted", skill.kind.key);
      }
   }

   public static boolean pausesPhase(EnderDragon dragon) {
      return dragon.hasData(BEDAttachments.SERVER) && !DragonPhase2.dying(dragon) && !dragon.isNoAi()
            && BetterEnderDragon.active(dragon) && (ServerData.of(dragon).ai.controls()
            || DragonPhase2.inTransition(dragon) || DragonPhase3.inTransition(dragon));
   }

   public static boolean replacesContact(EnderDragon d, ServerPlayer p) {
      if (!d.hasData(BEDAttachments.SERVER) || !pausesPhase(d)) return false;
      ServerData data = ServerData.of(d);
      return data.dragonSkill != null || biting(d) || !data.ai.controls() || data.ai.protectedAt(p,d.level().getGameTime());
   }

   public static Laser laser(EnderDragon dragon) { return dragon.getData(BEDAttachments.LASER); }

   public static boolean rebornFireball(DragonFireball fireball) {
      return Boolean.TRUE.equals(fireball.getExistingDataOrNull(BEDAttachments.FIREBALL));
   }

   public static boolean firesOnAnimation() {
      return MonsterKind.ENDER_DRAGON.enabled() && BEDConfig.on(BEDConfig.DRAGON_FIREBALL_SYNC);
   }

   public static boolean holdFireball(EnderDragon dragon, @Nullable LivingEntity target) {
      if (!BetterEnderDragon.active(dragon) || !firesOnAnimation()) return false;
      if (!(target instanceof ServerPlayer p) || !(dragon.level() instanceof ServerLevel level)) return false;
      ServerData data = ServerData.of(dragon);
      if (data.ai.controls() || data.dragonSkill != null) return true;
      if (!DomainAwareness.valid(p,level) || !data.ai.canSee(dragon,p)) return true;
      dragon.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
      data.dragonSkill = create(Action.FIREBALL,dragon,p);
      return true;
   }

   public static boolean biting(EnderDragon dragon) {
      if (!dragon.hasData(BEDAttachments.SERVER) || DragonPhase2.dying(dragon)
            || !ServerData.of(dragon).bite.active(dragon.level().getGameTime())
            || !BetterEnderDragon.active(dragon)) return false;
      var phase = dragon.getPhaseManager().getCurrentPhase().getPhase();
      return phase == EnderDragonPhase.CHARGING_PLAYER || phase == EnderDragonPhase.HOLDING_PATTERN;
   }

   public static void finishChargeBite(EnderDragon dragon, ServerLevel level) {
      if (!biting(dragon)) return;
      ChargeBite bite = ServerData.of(dragon).bite;
      if (!bite.consume(level.getGameTime())) return;
      var skill=ServerData.of(dragon).dragonSkill;
      Vec3 head=skill instanceof Bite ? skill.socket(dragon,ChargeBite.IMPACT,DragonSockets.Socket.MOUTH)
              : dragon.head.position();
      float damage = (float)BEDConfig.num(BEDConfig.DRAGON_CHARGE_BITE_DAMAGE);
      for (ServerPlayer player : level.players()) {
         if (validTarget(player, level) && bite.hits(head, player.getBoundingBox()))
            hurt(dragon, level, player, damage, Vec3.ZERO);
      }
      level.playSound(null, head.x, head.y, head.z, SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 2.0F, 0.6F);
   }

   static Controller ai(EnderDragon d) { return ServerData.of(d).ai; }

   private static float yawOf(Vec3 dir) { return (float)Math.toDegrees(Mth.atan2(dir.x, -dir.z)); }

   private static void setYaw(EnderDragon dragon, float yaw) {
      if (!ai(dragon).flight.rotate(dragon,yaw,6))
         ServerData.of(dragon).dragonSkill.fail("rotation blocked");
   }

   private static void turnTo(EnderDragon dragon, Vec3 direction, float maxStep) {
      if (direction.horizontalDistanceSqr() > 1.0E-6 && !ai(dragon).flight.rotate(dragon, yawOf(direction), maxStep))
         ServerData.of(dragon).dragonSkill.fail("rotation blocked");
   }

   private static void moveDragon(EnderDragon dragon, Vec3 point, Vec3 facing) {
      var skill = ServerData.of(dragon).dragonSkill;
      boolean dive = skill.kind == Action.FRACAS;
      if (!ai(dragon).flight.scripted(dragon,point,facing,
            BEDConfig.INTELLIGENCE.attackSpeed(DragonPhase3.phase(dragon)),dive?.27:.36,8))
         skill.fail("obstructed trajectory");
   }

   static void debug(ServerLevel level, String key, @Nullable String skill, Object... extra) {
      if (showcase()) {
         Object[] args = new Object[1 + extra.length];
         args[0] = skill == null ? "" : Component.translatable("betterenderdragon.dragon.skill." + skill);
         System.arraycopy(extra, 0, args, 1, extra.length);
         Component message = Component.translatable("betterenderdragon.dragon.debug." + key, args).withStyle(ChatFormatting.LIGHT_PURPLE);

         for (ServerPlayer player : level.players()) {
            player.sendSystemMessage(message);
         }

         BetterEnderDragon.LOGGER.info("[Ender Dragon Reborn] dragon showcase: {} {} {}", new Object[]{key, skill, Arrays.toString(extra)});
      }
   }

   private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
      return new Vec3(Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z));
   }

   private static double smooth(double t) {
      t = Mth.clamp(t, 0.0, 1.0);
      return t * t * (3.0 - 2.0 * t);
   }

   private static Vec3 ground(ServerLevel level, Vec3 at) {
      if (!ChunkAvailability.hasChunk(level, BlockPos.containing(at))) return at;
      BlockPos top = level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
      return top.getY() > level.getMinBuildHeight() && !(top.getY() > at.y + 1.0) ? new Vec3(at.x, top.getY(), at.z) : at;
   }

   private static boolean validTarget(ServerPlayer p, ServerLevel level) {
      return DomainAwareness.valid(p,level);
   }

   private static List<ServerPlayer> targets(ServerLevel level, Vec3 center, double range) {
      List<ServerPlayer> found = new ArrayList<>();

      for (ServerPlayer player : level.players()) {
         if (validTarget(player, level)) {
            double dx = player.getX() - center.x;
            double dz = player.getZ() - center.z;
            if (dx * dx + dz * dz <= range * range && Math.abs(player.getY() - center.y) <= 6.0) {
               found.add(player);
            }
         }
      }

      return found;
   }

   private static boolean hurt(EnderDragon d, ServerLevel l, ServerPlayer target, float damage, Vec3 push) {
      return hurt(d,l,target,damage,push,true);
   }

   private static boolean hurt(EnderDragon d,ServerLevel level,ServerPlayer target,float damage,Vec3 push,boolean resistible) {
      return hurt(d,level,target,damage,push,resistible,null);
   }

   static boolean hurt(EnderDragon d,ServerLevel level,ServerPlayer target,float damage,Vec3 push,boolean resistible,Vec3 source) {
      Skill skill = ServerData.of(d).dragonSkill;
      Action kind = skill == null ? Action.BITE : skill.kind;
      Vec3 from=source!=null?source:kind==Action.BITE || kind==Action.RAPT?d.head.position()
            : kind==Action.SWEEP?d.getSubEntities()[5].getBoundingBox().getCenter()
            : kind==Action.BUFFET || kind==Action.GALE?d.getSubEntities()[target.distanceToSqr(d.getSubEntities()[6])<
                  target.distanceToSqr(d.getSubEntities()[7])?6:7].getBoundingBox().getCenter():d.position().add(0,1.3,0);
      if ((skill != null && skill.failed) || !DomainAwareness.allows(d, target)
            || !DomainAwareness.visible(d, from, target.getEyePosition())
            || !ai(d).claim(target, kind, level.getGameTime())) return false;
      if (damage > 0) {

         if (!target.hurt(level.damageSources().mobAttack(d), damage)) return false;
         var cue = switch (kind) {
            case BITE, RAPT -> GuardianImpact.Cue.DRAGON_FANG;
            case SWEEP -> GuardianImpact.Cue.DRAGON_TAIL;
            case BUFFET, GALE, VOID_CYCLONE -> GuardianImpact.Cue.DRAGON_WING;
            case FRACAS, ECLIPSE_DIVE, FALL_OF_ETERNITY -> GuardianImpact.Cue.DRAGON_LANDING;
            default -> null;
         };
         if (cue != null) {
            var action = d.getExistingDataOrNull(BEDAttachments.STATE);
            GuardianImpact.send(level, d, action == null ? level.getGameTime() : action.start(),
                  cue, target.getBoundingBox().getCenter(), target.position().subtract(from).normalize());
         }
      }
      if (skill != null && skill.target == target) skill.hit = true;
      if (push.lengthSqr() > 0) {
         double resist = resistible ? 1 - Mth.clamp(target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),0,1) : 1;
         target.setDeltaMovement(target.getDeltaMovement().add(push.x*resist,push.y,push.z*resist));
         target.hasImpulse = target.hurtMarked = true;
      }
      return true;
   }

   abstract static class Skill {
      final Action kind;
      final int length;
      final EnderDragonPhase<?> phase;
      final ServerPlayer target;
      long start = -1, queued = -1, previous = -1;
      boolean failed, hit, deployed;
      String reason = "";

      Skill(Action kind, double seconds, ServerPlayer target, EnderDragonPhase<?> phase) {
         this.kind = kind;
         this.length = (int)Math.ceil(seconds*20);
         this.target = target;
         this.phase = phase;
      }

      final void fail(String why) { failed = true; reason = why; }

      final Result tick(EnderDragon d, ServerLevel level, long now) {
         if (previous == now) return Result.RUNNING;
         if (previous >= 0 && now != previous+1) {
            reason = "non-contiguous tick";
            return Result.INTERRUPTED;
         }
         previous = now;
         if (queued < 0) queued = now;
         if (!validTarget(target,level) || !ai(d).within(d,target) || !enabled(kind,d)
               || Holds.isHeld(target) && !Holds.isHeldBy(target,d)) {
            reason = "lost target or disabled";
            return Result.CANCELLED;
         }
         if (start >= 0 && now-start >= length) {
            if (now-start != length || this instanceof Fracas crash && !crash.landed) {
               reason = "interrupted timeline";
               return Result.INTERRUPTED;
            }
            return Result.COMPLETED;
         }
         if ((start<0 || !(locked() || kind==Action.BITE || kind==Action.LASER))
               && !Holds.isHeldBy(target,d) && !ai(d).canSee(d,target)) {
            reason = "line of sight lost";
            return Result.CANCELLED;
         }
         if (start < 0 && ai(d).flight.stalled()) {
            reason = "blocked approach";
            Holds.releaseBy(d);
            return Result.FAILED;
         }
         if (start < 0) {
            Result ready = prepare(d,level,now);
            if (ready != Result.COMPLETED) return ready;
            start = now;
            if (d.getPhaseManager().getCurrentPhase().isSitting()) FlightController.stop(d);
            ai(d).cast(kind,target,now);
            if (kind==Action.FALL_OF_ETERNITY) ServerData.of(d).ultimateUsed=true;
            onCommit(d,level,now);
            if (kind != Action.FIREBALL || firesOnAnimation()) MonsterStates.play(d,kind.key,now);
            debug(level,"cast",kind.key);
         }
         int age = (int)(now-start);
         ai(d).advance(kind,age);
         step(d,level,age);
         int release = kind == Action.FIREBALL && !firesOnAnimation() ? 0 : kind.impact;
         if (!deployed && (hit || !failed && age >= release)) {
            deployed = true;
            // Persist consumption even if the owner unloads before the animation finishes.
            if (!showcase()) ServerData.of(d).cooldown(kind.key, now, cooldown() * Config.cooldownScale(DragonPhase3.phase(d)));
         }
         return failed ? Result.FAILED : Result.RUNNING;
      }

      final Vec3 socket(EnderDragon d,int age,DragonSockets.Socket point) {
         var pose=ai(d).flight.pose(d);
         return d.position().add(DragonSockets.offset(pose,kind,age,FlightPose.elevation(d,target),point));
      }

      Result prepare(EnderDragon d, ServerLevel l, long now) {
         if (!ai(d).clearWindow(target,kind,now)) {
            reason = "hazard conflict";
            return Result.CANCELLED;
         }
         return Result.COMPLETED;
      }
      double cooldown() {
         return switch (kind) {
            case BUFFET -> BEDConfig.num(BEDConfig.DRAGON_WING_BUFFET_COOLDOWN);
            case SWEEP -> BEDConfig.num(BEDConfig.DRAGON_TAIL_SWEEP_COOLDOWN);
            case BITE -> 6;
            case FIREBALL -> 4;
            default -> throw new IllegalStateException(kind.key);
         };
      }
      boolean locked() { return false; }
      void onCommit(EnderDragon d,ServerLevel level,long now) { }
      abstract void step(EnderDragon d, ServerLevel level, int age);
      EnderDragonPhase<?> nextPhase() { return phase; }
      void release(EnderDragon d) {}
      void onEnd(ServerData data,long now) {}
   }

   private abstract static class AirSkill extends Skill {
      private Vec3 stage, observed;
      private long reconsider;

      AirSkill(Action kind, double seconds, ServerPlayer target) {
         super(kind, seconds, target, EnderDragonPhase.HOLDING_PATTERN);
      }

      @Override abstract double cooldown();
      abstract Vec3 startPoint(EnderDragon d);
      double startRadius() { return 10; }
      void begin(EnderDragon d, ServerLevel level) {}

      @Override final Result prepare(EnderDragon d, ServerLevel level, long now) {
         if (stage == null || now >= reconsider && observed.distanceToSqr(target.position()) > 16) {
            observed = target.position();
            stage = ai(d).flight.stage(d,startPoint(d),observed,kind);
            reconsider=now+18;
            if (stage == null) {
               reason = "no safe approach";
               return Result.FAILED;
            }
         }
         Vec3 point = stage;
         Vec3 delta = target.position().subtract(d.position());
         double alignment = new Frame(d).front.dot(delta.multiply(1,0,1).normalize());
         double radius = kind == Action.FRACAS || kind == Action.RAPT ? 4.5 : startRadius();
         boolean viable = d.position().distanceToSqr(point) <= radius*radius && alignment > .67
               && ai(d).clearWindow(target,kind,now);
         if (kind == Action.RAPT && !Rapt.canTarget(level,target)
               || kind == Action.FRACAS && (!target.onGround() || !DomainAwareness.exposed(level,target.blockPosition()))) {
            reason = "landing target lost";
            return Result.CANCELLED;
         }
         if (kind == Action.GALE) viable &= delta.horizontalDistanceSqr() <= 24*24 && Math.abs(delta.y) < 18;
         Result result = State.approach(now-queued,viable);
         if (result == Result.RUNNING) ai(d).approach(d,point,target.position(),now);
         else if (result == Result.FAILED) reason = "approach timeout";
         else begin(d,level);
         return failed ? Result.FAILED : result;
      }

      final Vec3 awayFromTarget(EnderDragon d) {
         Vec3 v = d.position().subtract(target.position()).multiply(1,0,1);
         if (v.lengthSqr() < .001) v = new Vec3(1,0,0);
         return v.normalize().yRot((float)(ai(d).spread(target)*.14));
      }
   }

   private static final class Fireball extends Skill {
      Fireball(ServerPlayer target, EnderDragonPhase<?> phase) { super(Action.FIREBALL,1,target,phase); }

      @Override void step(EnderDragon d, ServerLevel level, int age) {
         if (age<=11) {
            Vec3 heading=new Frame(d).front;
            if (!ai(d).flight.castStep(d,d.position().add(heading.scale(4)),ai(d).predict(d,target,5),
                  BEDConfig.INTELLIGENCE.flightSpeed(DragonPhase3.phase(d))*.83)) {
               fail("fireball pass obstructed");
               return;
            }
         }
         if (failed || age != (firesOnAnimation() ? 11 : 0)) return;
         Vec3 from = socket(d,age,DragonSockets.Socket.MOUTH);
         Vec3 aim = ai(d).predict(d,target,from.distanceTo(target.position())/1.25).add(0,target.getBbHeight()*.5,0);
         Vec3 dir = aim.subtract(from).normalize();
         if (dir.multiply(1,0,1).normalize().dot(new Frame(d).front) < .3 || !DomainAwareness.visible(d,from,aim)) {
            fail("fire lane lost");
            return;
         }
         DragonFireball ball = new DragonFireball(level,d,dir);
         ball.moveTo(from.x,from.y,from.z,0,0);
         ball.setData(BEDAttachments.FIREBALL, true);
         if (!level.addFreshEntity(ball)) { fail("fireball spawn"); return; }
         if (!d.isSilent()) level.levelEvent(null,1017,d.blockPosition(),0);
         ai(d).shot(ball);
         ai(d).launched(target,kind,level.getGameTime(),90);
      }
   }

   private static final class Bite extends Skill {
      private Vec3 from, end, heading;
      Bite(ServerPlayer p, EnderDragonPhase<?> phase) { super(Action.BITE,ChargeBite.DURATION/20.0,p,phase); }

      @Override Result prepare(EnderDragon d, ServerLevel level, long now) {
         from = d.position();
         end = ai(d).intercept(d,target);
         heading = end.subtract(from);
         if (heading.lengthSqr() > 34*34 || heading.multiply(1,0,1).normalize().dot(new Frame(d).front) < .58
               || !ai(d).flight.path(d,heading,end,end.add(heading.multiply(1,0,1).normalize().scale(4)).add(0,2.2,0))) {
            reason = "unsafe intercept";
            return Result.FAILED;
         }
         return super.prepare(d,level,now);
      }

      @Override void step(EnderDragon d, ServerLevel l, int age) {
         Vec3 previous=age==ChargeBite.IMPACT ? socket(d,age-1,DragonSockets.Socket.MOUTH) : d.head.position();
         ServerData.of(d).bite.beginTick(l.getGameTime(),true,false,previous);
         double t = Math.min(1, (double)age/ChargeBite.IMPACT);
         Vec3 at = from.lerp(end, smooth(t));
         if (age > ChargeBite.IMPACT) {
            int exit=age-ChargeBite.IMPACT;
            at=end.add(heading.multiply(1,0,1).normalize().scale(.45*exit)).add(0,.045*exit*exit,0);
         }
         if (!ai(d).flight.scripted(d,at,heading,BEDConfig.INTELLIGENCE.attackSpeed(DragonPhase3.phase(d)),.30,8))
            fail("bite blocked");
      }
   }

   static final class CrystalLaser extends DragonSkills.AirSkill {
      private static final int CHARGE = 20;
      private static final double SPEED = 0.35;
      private static final double RADIUS = 1.2;
      private static final int HIT_EVERY = 10;
      private @Nullable Vec3 end;

      CrystalLaser(ServerPlayer target) {
         super(Action.LASER, 4.0, target);
      }

      static boolean allowed(EnderDragon dragon) {
         return DragonPhase2.active(dragon) && !DragonPhase2.inTransition(dragon);
      }

      @Override
      double cooldown() {
         return BEDConfig.num(BEDConfig.DRAGON_LASER_COOLDOWN);
      }

      @Override
      Vec3 startPoint(EnderDragon dragon) {
         return this.target.position().add(this.awayFromTarget(dragon).scale(18.0)).add(0.0, 10.0, 0.0);
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         Vec3 aimPoint = ai(dragon).predict(dragon,target,4);
         Vec3 want = aimPoint.add(awayFromTarget(dragon).scale(16)).add(0,10,0);
         if (!ai(dragon).flight.scripted(dragon,want,aimPoint.subtract(dragon.position()),.4,.14,5)) {
            fail("laser strafe blocked");
            return;
         }

         Vec3 crystal = socket(dragon,age,DragonSockets.Socket.CRYSTAL);
         if (dragon.distanceToSqr(target)>65*65) {
            fail("lost laser lane");
            return;
         }
         if (age < CHARGE) {
            charge(dragon, level, crystal, age);
         } else {
            Vec3 aim = aimPoint.add(0,target.getBbHeight()*.5,0);
            if (this.end == null) {
               Vec3 back = crystal.subtract(aim);
               this.end = aim.add(back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize().scale(4.0));
               level.playSound(null, crystal.x, crystal.y, crystal.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 5.0F, 0.6F);
               level.playSound(null, crystal.x, crystal.y, crystal.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3.0F, 1.4F);
            } else {
               Vec3 lead=aim.subtract(this.end);
               if (age<CHARGE+12 && DomainAwareness.visible(dragon,crystal,aim))
                  this.end=this.end.add(lead.length()>SPEED?lead.normalize().scale(SPEED):lead);
            }

            if (!DomainAwareness.loaded(level,crystal,end)) { fail("unloaded beam"); return; }
            Vec3 tip = level.clip(new ClipContext(crystal, this.end, Block.COLLIDER, Fluid.NONE, dragon)).getLocation();
            setLaser(dragon, new Laser(2, crystal, tip));

            if ((age - CHARGE) % HIT_EVERY == 0) {
               float damage = (float)BEDConfig.num(BEDConfig.DRAGON_LASER_DAMAGE);

               for (ServerPlayer player : level.players()) {
                  if (DomainAwareness.allows(dragon,player) && DragonTactics.intersects(player,crystal,tip,RADIUS)
                        && DomainAwareness.visible(dragon,crystal,player.getEyePosition())
                        && ai(dragon).claim(player,kind,level.getGameTime())) {
                     com.bich.shenron.world.fracture.DomainCombat.crystalLaser(dragon, player, damage);
                  }
               }

               level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 4.0F, 1.6F);
               level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.5F, 1.3F);
            }
         }
      }

      private static void charge(EnderDragon dragon, ServerLevel level, Vec3 crystal, int age) {
         if (age == 0) {
            setLaser(dragon, new Laser(1, crystal, crystal));
            level.playSound(null, crystal.x, crystal.y, crystal.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 5.0F, 1.2F);
            level.playSound(null, crystal.x, crystal.y, crystal.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 1.0F);
         }

         if (age == 8) {
            level.playSound(null, crystal.x, crystal.y, crystal.z, SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 4.0F, 0.8F);
         }
      }

      @Override
      void release(EnderDragon dragon) {
         setLaser(dragon, Laser.NONE);
      }

      private static void setLaser(EnderDragon dragon, Laser laser) {
         if (!laser.equals(dragon.getExistingDataOrNull(BEDAttachments.LASER))) dragon.setData(BEDAttachments.LASER, laser);
      }
   }

   private static final class Fracas extends DragonSkills.AirSkill {
      private static final int DIVE = 13;
      private static final int IMPACT = 23;
      private static final int ROAR = 36;
      private @Nullable Vec3 from;
      private @Nullable Vec3 diveFrom;
      private @Nullable Vec3 impact;
      private Vec3 forward = Vec3.ZERO;

      private boolean landed;

      Fracas(ServerPlayer target) {
         super(Action.FRACAS, 2.2, target);
      }

      @Override
      double cooldown() {
         return BEDConfig.num(BEDConfig.DRAGON_FRACAS_COOLDOWN);
      }

      @Override
      Vec3 startPoint(EnderDragon dragon) {
         return this.target.position().add(this.awayFromTarget(dragon).scale(14.0)).add(0.0, 14.0, 0.0);
      }

      @Override
      void begin(EnderDragon dragon, ServerLevel level) {
         this.from = dragon.position();
         this.impact = ai(dragon).flight.landing(dragon,ai(dragon).landing(dragon,target),target.getY());
         if (impact == null) { fail("unsupported landing"); return; }
         Vec3 flat = impact.subtract(from).multiply(1,0,1);
         this.forward = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
         Vec3 top = from.add(0,4,0).add(forward.scale(2));
         if (top.distanceToSqr(impact)>26.8*26.8 || !ai(dragon).flight.path(dragon,forward,top,impact,impact.add(0,8,0)))
            fail("unsafe dive or takeoff");
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         if (this.from != null) {
            ai(dragon).flight.landingMode(impact.y);
            if (age <= DIVE) {
               Vec3 top = this.from.add(0.0, 4.0, 0.0).add(this.forward.scale(2.0));
               DragonSkills.moveDragon(dragon, DragonSkills.lerp(this.from, top, DragonSkills.smooth(age / 13.0)), this.forward);
               if (!failed && age == DIVE) {
                  this.diveFrom = dragon.position();
                  if (!ai(dragon).flight.path(dragon,forward,impact,impact.add(0,8,0))) fail("unsafe landing");
               }
            } else if (this.diveFrom != null && this.impact != null) {
               if (age <= IMPACT) {
                  double t = (age - 13) / 10.0;
                  DragonSkills.moveDragon(dragon, DragonSkills.lerp(this.diveFrom, this.impact, smooth(t)), this.forward);
                  if (age == IMPACT) {
                     if (failed || dragon.position().distanceToSqr(impact) > .64
                           || !ai(dragon).flight.supported(dragon) || !ChunkAvailability.hasChunk(level, BlockPos.containing(impact))
                           || level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(impact)).getY() != impact.y) {
                        fail("missed landing");
                        return;
                     }
                     crash(dragon, level, this.impact);
                     landed = true;
                  }
               } else {
                  FlightController.stop(dragon);
                  if (age == ROAR && !dragon.isSilent()) {
                     level.playSound(null, dragon.getX(), dragon.getY(), dragon.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0F, 0.8F);
                  }
               }
            }
         }
      }

      private static void crash(EnderDragon dragon, ServerLevel level, Vec3 center) {
         double radius = BEDConfig.num(BEDConfig.DRAGON_FRACAS_RADIUS);
         double max = BEDConfig.num(BEDConfig.DRAGON_FRACAS_DAMAGE);
         double min = Math.min(max, BEDConfig.num(BEDConfig.DRAGON_FRACAS_MIN_DAMAGE));

         for (ServerPlayer player : DragonSkills.targets(level, center, radius)) {
            Vec3 d = new Vec3(player.getX() - center.x, 0.0, player.getZ() - center.z);
            double f = Mth.clamp(d.length() / radius, 0.0, 1.0);
            Vec3 out = d.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : d.normalize();
            double push = 1.8 * (1.0 - 0.5 * f);
            DragonSkills.hurt(dragon, level, player, (float)Mth.lerp(f, max, min), new Vec3(out.x * push, 0.6, out.z * push));
         }

         DragonEffects.shockwave(level, center, radius, 1.0F);
         DragonEffects.shake(level, center, 16.0, 1.0F, 14);
         DragonEffects.screenFx(level, center, (byte)2);
      }

      @Override
      EnderDragonPhase<?> nextPhase() {
         return landed ? EnderDragonPhase.SITTING_SCANNING : phase;
      }

      @Override
      void onEnd(ServerData data, long now) {
         if (landed) data.groundUntil = now + (DragonSkills.showcase() ? 72000L : Math.round(BEDConfig.num(BEDConfig.DRAGON_FRACAS_GROUND_TIME) * 20.0));
      }
   }

   private static final class Frame {
      final Vec3 origin;
      final Vec3 front;
      final Vec3 left;
      final Vec3 frontLeft;

      Frame(EnderDragon dragon) {
         float yaw = dragon.getYRot() * (float) (Math.PI / 180.0);
         this.origin = dragon.position();
         this.front = new Vec3(Mth.sin(yaw), 0.0, -Mth.cos(yaw));
         this.left = new Vec3(this.front.z, 0.0, -this.front.x);
         this.frontLeft = this.front.add(this.left).normalize();
      }

      Vec3 flat(LivingEntity target) {
         return new Vec3(target.getX() - this.origin.x, 0.0, target.getZ() - this.origin.z);
      }
   }

   private static final class PlasmaBarrage extends DragonSkills.AirSkill {
      private static final int CHARGE = 20;
      private static final int[] SPITS = new int[]{20, 24, 30, 34, 40, 44, 50, 54, 60};
      private static final double BOLT_SPEED = 1.6;

      PlasmaBarrage(ServerPlayer target) {
         super(Action.PLASMA, 4.0, target);
      }

      @Override
      double cooldown() {
         return BEDConfig.num(BEDConfig.DRAGON_PLASMA_COOLDOWN);
      }

      @Override
      Vec3 startPoint(EnderDragon dragon) {
         return this.target.position().add(this.awayFromTarget(dragon).scale(22.0)).add(0.0, 12.0, 0.0);
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         Vec3 aim=ai(dragon).predict(dragon,target,6);
         Vec3 radial=awayFromTarget(dragon).multiply(1,0,1).normalize();
         Vec3 side=radial.yRot((float)(Math.PI*.5));
         Vec3 goal=aim.add(radial.scale(24)).add(side.scale(6+age*.15)).add(0,12,0);
         if (!ai(dragon).flight.scripted(dragon,goal,aim.subtract(dragon.position()),.82,.14,5)) {
            fail("barrage strafe blocked");
            return;
         }

         if (failed) return;
         Vec3 mouth = socket(dragon,age,DragonSockets.Socket.MOUTH);
         if (age <= CHARGE) {
            charge(dragon, level, mouth, age);
         }

         int bolts = Math.min(SPITS.length, BEDConfig.num(BEDConfig.DRAGON_PLASMA_BOLTS));

         for (int i = 0; i < bolts; i++) {
            if (age == SPITS[i]) {
               this.spit(dragon, level, mouth, i, i == bolts - 1);
            }
         }
      }

      private static void charge(EnderDragon dragon, ServerLevel level, Vec3 mouth, int age) {
         if (age == 0) {
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 5.0F, 0.5F);
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 4.0F, 0.6F);
         }

         if (age == 4) {
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 4.0F, 0.7F);
         }

         if (age == 12) {
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 4.0F, 0.6F);
         }
      }

      private void spit(EnderDragon dragon, ServerLevel level, Vec3 mouth, int index, boolean last) {
         if (DragonSkills.validTarget(this.target, level)) {
            Vec3 aimAt = ai(dragon).predict(dragon,target,mouth.distanceTo(target.position()) / BOLT_SPEED)
                  .add(0,target.getBbHeight()*.4,0);
            Vec3 dir = aimAt.subtract(mouth).normalize();
            if (failed || dir.multiply(1,0,1).normalize().dot(new Frame(dragon).front) < .35
                  || !DomainAwareness.visible(dragon,mouth,aimAt)) { fail("plasma lane lost"); return; }
            if (!last) {
               double side = index % 2 == 0 ? 4 : -4;
               Vec3 fan = dir.yRot((float)Math.toRadians(side - ai(dragon).spread(target)*2));
               if (DomainAwareness.visible(dragon,mouth,mouth.add(fan.scale(mouth.distanceTo(aimAt))))) dir = fan;
            }

            PlasmaBolt bolt = new PlasmaBolt(level, dragon, last);
            bolt.setPos(mouth.x, mouth.y - bolt.getBbHeight() / 2.0, mouth.z);
            bolt.shoot(dir.x, dir.y, dir.z, 1.6F, 0.0F);
            if (!level.addFreshEntity(bolt)) { fail("plasma spawn"); return; }
            ai(dragon).shot(bolt);
            ai(dragon).launched(target,kind,level.getGameTime(),(int)Math.ceil(mouth.distanceTo(aimAt)/BOLT_SPEED)+9);
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 5.0F, last ? 0.5F : 0.7F);
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 3.0F, 0.5F);
            DragonEffects.shakePlayer(this.target, last ? 0.3F : 0.15F, 4);
         }
      }
   }

   private static final class Rapt extends DragonSkills.AirSkill {
      private static final int GRAB = 18;
      private static final int DROP = 48;
      private static final double GRAB_RADIUS = 3.5;
      private @Nullable Vec3 swoopFrom;
      private @Nullable Vec3 grabAt;
      private @Nullable Vec3 climbFrom;
      private @Nullable Vec3 climbTo;
      private Vec3 forward = Vec3.ZERO;
      private boolean holding;

      Rapt(ServerPlayer target) {
         super(Action.RAPT, 3.0, target);
      }

      static boolean canTarget(ServerLevel level, LivingEntity target) {
         return target.onGround() && !Holds.isHeld(target) && !target.isPassenger() && DomainAwareness.exposed(level,target.blockPosition());
      }

      @Override
      double cooldown() {
         return BEDConfig.num(BEDConfig.DRAGON_RAPT_COOLDOWN);
      }

      @Override
      Vec3 startPoint(EnderDragon dragon) {
         return this.target.position().add(this.awayFromTarget(dragon).scale(18.0)).add(0.0, 9.0, 0.0);
      }

      @Override
      void begin(EnderDragon dragon, ServerLevel level) {
         this.swoopFrom = dragon.position();
         this.grabAt = ai(dragon).predict(dragon,target,12).add(0,2.2,0);
         if (!canTarget(level,target)) { fail("invalid grab"); return; }
         Vec3 flat = new Vec3(this.grabAt.x - this.swoopFrom.x, 0.0, this.grabAt.z - this.swoopFrom.z);
         this.forward = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
         climbTo = grabAt.add(0,BEDConfig.num(BEDConfig.DRAGON_RAPT_HEIGHT),0).add(forward.scale(14));
         Vec3 paws = forward.scale(-.8).add(0,-2.2,0);
         var flight = ai(dragon).flight;
         if (!flight.path(dragon,forward,grabAt,climbTo,climbTo.add(forward.scale(10)).add(0,1.2,0))
               || !flight.carry(target,grabAt.add(paws),climbTo.add(paws))) fail("unsafe grab or release");
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         if (this.swoopFrom != null && this.grabAt != null) {
            if (age <= GRAB) {
               DragonSkills.moveDragon(dragon, DragonSkills.lerp(this.swoopFrom, this.grabAt, DragonSkills.smooth((double)age / GRAB)), this.forward);
               if (!failed && age == GRAB) {
                  this.grab(dragon, level);
               }
            } else {
               if (this.climbFrom == null) {
                  this.climbFrom = dragon.position();
               }

               if (age <= DROP) {
                  DragonSkills.moveDragon(dragon, DragonSkills.lerp(this.climbFrom, this.climbTo, DragonSkills.smooth((double)(age - GRAB) / (DROP - GRAB))), this.forward);
                  if (!failed && this.holding) {
                     this.carry(dragon);
                  }

                  if (!failed && age == DROP) {
                     this.drop(dragon);
                  }
               } else {
                  DragonSkills.moveDragon(dragon, dragon.position().add(this.forward.scale(0.9)).add(0.0, 0.1, 0.0), this.forward);
               }
            }
         }
      }

      private void grab(EnderDragon dragon, ServerLevel level) {
         Vec3 exit = climbTo;
         Vec3 paws = forward.scale(-.8).add(0,-2.2,0);
         if (grabAt == null || !canTarget(level,target) || dragon.position().distanceToSqr(grabAt) >= 1
               || target.position().add(0,1,0).distanceTo(grabAt) > GRAB_RADIUS) {
            fail("grab missed");
         } else if (!ai(dragon).flight.path(dragon,forward,exit,exit.add(forward.scale(10)).add(0,1.2,0))
               || !ai(dragon).flight.carry(target,dragon.position().add(paws),exit.add(paws))
               || !DomainAwareness.visible(dragon,target.getEyePosition(),exit.add(0,-.7,0))) {
            fail("carry lane lost");
         } else if (!DragonSkills.hurt(dragon,level,target,(float)BEDConfig.num(BEDConfig.DRAGON_RAPT_DAMAGE),Vec3.ZERO)
               || !validTarget(target,level)) {
            fail("grab resisted");
         } else {
            Holds.hold(this.target, dragon, 35);
            this.holding = true;
            level.playSound(null, this.target.getX(), this.target.getY(), this.target.getZ(), SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 3.0F, 0.5F);
            DragonEffects.shockwave(level,this.target.position(),2.1,.42f);
         }
      }

      private void carry(EnderDragon dragon) {
         if (!Holds.isHeldBy(target,dragon) || target.isPassenger() || !target.isAlive()) {
            fail("hold lost");
         } else {
            Vec3 paws = dragon.position().add(forward.scale(-.8)).add(0,-2.2,0);
            Vec3 shift = paws.subtract(target.position());
            if (shift.lengthSqr() > 25 || !ai(dragon).flight.carry(target,paws,paws)) {
               fail("carry path blocked");
               return;
            }
            this.target.teleportTo(paws.x, paws.y, paws.z);
            this.target.setDeltaMovement(dragon.getDeltaMovement());
            this.target.resetFallDistance();
         }
      }

      private void drop(EnderDragon dragon) {
         if (this.holding) {
            this.release(dragon);
            this.target.setDeltaMovement(this.forward.scale(0.5));
            this.target.hasImpulse = true;
            this.target.hurtMarked = true;
         }
      }

      @Override
      void release(EnderDragon dragon) {
         if (this.holding) {
            this.holding = false;
            if (Holds.isHeldBy(target, dragon)) Holds.release(target);
         }
      }
   }

   private static final class TailSweep extends DragonSkills.Skill {
      static final double RANGE = 12.0;
      private static final int HIT = 14;
      private float fromYaw;
      private float spin;

      TailSweep(ServerPlayer target, EnderDragonPhase<?> phase) {
         super(Action.SWEEP, 1.6, target, phase);
      }

      static boolean inZone(DragonSkills.Frame frame, LivingEntity target) {
         double dist = frame.flat(target).length();
         return dist <= RANGE && dist >= 2.5 && frame.flat(target).dot(frame.front) <= 0.5;
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         if (age == 0) {
            this.fromYaw = dragon.getYRot();
            this.spin = 0.0F;
            ServerPlayer target = this.target;
            if (target != null) {
               DragonSkills.Frame frame = new DragonSkills.Frame(dragon);
               Vec3 d = frame.flat(target);
               boolean behind = d.dot(frame.front) < -0.5 * d.length();
               this.spin=behind?0:(d.dot(frame.left)>=0?40:-40);
            }
         }

         if (age <= HIT) {
            DragonSkills.setYaw(dragon, this.fromYaw + this.spin * (float)DragonSkills.smooth(age / 14.0));
         }

         if (!failed && age == HIT) {
            DragonSkills.Frame frame = new DragonSkills.Frame(dragon);
            float damage = (float)BEDConfig.num(BEDConfig.DRAGON_TAIL_SWEEP_DAMAGE);
            double push = BEDConfig.num(BEDConfig.DRAGON_TAIL_SWEEP_KNOCKBACK);

            for (ServerPlayer player : DragonSkills.targets(level, frame.origin, 13.0)) {
               Vec3 d = frame.flat(player);
               if (!(d.length() > 13.0) && !(d.dot(frame.front) > 0.5)) {
                  Vec3 side = frame.left.scale(d.dot(frame.left) >= 0.0 ? 1.0 : -1.0);
                  Vec3 dir = side.add(d.length() < 0.001 ? Vec3.ZERO : d.normalize().scale(0.4)).normalize();
                  var pose=ai(dragon).flight.pose(dragon);
                  var tip=dragon.position().add(pose.offset(5));
                  var base=dragon.position().add(pose.offset(3));
                  var swept=base.add(tip.subtract(base).yRot((float)Math.toRadians(d.dot(frame.left)>0?30:-30)));
                  if (DragonTactics.intersects(player,base,tip,1.5)
                        || DragonTactics.intersects(player,tip,swept,1.65) || DragonTactics.intersects(player,base,swept,1.2))
                     DragonSkills.hurt(dragon,level,player,damage,new Vec3(dir.x*push,.4,dir.z*push),true,tip);

               }
            }

            GuardianImpact.send(level, dragon, level.getGameTime() - age, GuardianImpact.Cue.DRAGON_TAIL,
                  frame.origin.subtract(frame.front.scale(6)).add(0, .65, 0), frame.front.reverse());

            level.playSound(null, frame.origin.x, frame.origin.y, frame.origin.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 3.0F, 0.5F);
            level.playSound(null, frame.origin.x, frame.origin.y, frame.origin.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0F, 0.7F);
         }
      }
   }

   private static final class WingBuffet extends DragonSkills.Skill {
      static final double RANGE = 8.0;
      private static final int HIT = 9;
      private float fromYaw;
      private float toYaw;

      WingBuffet(ServerPlayer target, EnderDragonPhase<?> phase) {
         super(Action.BUFFET, 0.9, target, phase);
      }

      static boolean inZone(DragonSkills.Frame frame, LivingEntity target) {
         Vec3 d = frame.flat(target);
         double dist = d.length();
         return dist <= RANGE && (dist < 0.001 || d.scale(1.0 / dist).dot(frame.front) > -0.3);
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         if (age == 0) {
            this.fromYaw = this.toYaw = dragon.getYRot();
            ServerPlayer target = this.target;
            if (target != null) {
               Vec3 d = new Vec3(target.getX() - dragon.getX(), 0.0, target.getZ() - dragon.getZ());
               this.toYaw=this.fromYaw+Mth.clamp(Mth.wrapDegrees(yawOf(new Vec3(-d.z,0,d.x))-this.fromYaw),-33,33);
            }
         }

         if (age <= HIT) {
            DragonSkills.setYaw(dragon, Mth.lerp((float)DragonSkills.smooth(age / 9.0), this.fromYaw, this.toYaw));
         }

         if (!failed && age == HIT) {
            DragonSkills.Frame frame = new DragonSkills.Frame(dragon);
            float damage = (float)BEDConfig.num(BEDConfig.DRAGON_WING_BUFFET_DAMAGE);
            double push = BEDConfig.num(BEDConfig.DRAGON_WING_BUFFET_KNOCKBACK);

            var pose=ai(dragon).flight.pose(dragon);
            int side=frame.flat(target).dot(frame.left)>=0?1:-1;
            Vec3 wing=dragon.position().add(pose.wing(side,8));
            Vec3 shoulder=dragon.position().add(pose.wing(side,3));
            for (ServerPlayer player:DragonSkills.targets(level,frame.origin,13)) {
                if (DragonTactics.intersects(player,shoulder,wing,2) && frame.flat(player).dot(frame.left)*side>=-.4) {
                    var away=player.position().subtract(shoulder).multiply(1,0,1).normalize();
                    DragonSkills.hurt(dragon,level,player,damage,new Vec3(away.x*push,.45,away.z*push),true,shoulder);
                }
            }

            Vec3 gust = frame.origin.add(frame.frontLeft.scale(4.0));
            GuardianImpact.send(level, dragon, level.getGameTime() - age, GuardianImpact.Cue.DRAGON_WING,
                  gust.add(0, .42, 0), frame.frontLeft);
            level.playSound(null, gust.x, gust.y, gust.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 4.0F, 0.6F);
         }
      }
   }

   private static final class WingGale extends DragonSkills.AirSkill {
      private static final int[] PUSHES = new int[]{20, 36, 52};
      private static final double RANGE = 24.0;
      private static final double HALF_CONE_COS = Math.cos(Math.toRadians(35.0));

      WingGale(ServerPlayer target) {
         super(Action.GALE, 3.2, target);
      }

      @Override
      double cooldown() {
         return BEDConfig.num(BEDConfig.DRAGON_WING_GALE_COOLDOWN);
      }

      @Override
      Vec3 startPoint(EnderDragon dragon) {
         return this.target.position().add(this.awayFromTarget(dragon).scale(14.0)).add(0.0, 6.0, 0.0);
      }

      @Override
      double startRadius() {
         return 10.0;
      }

      @Override
      void step(EnderDragon dragon, ServerLevel level, int age) {
         Vec3 center = ai(dragon).landing(dragon,target);
         Vec3 want = center.add(awayFromTarget(dragon).scale(12)).add(0,5,0);
         if (!ai(dragon).flight.scripted(dragon,want,center.subtract(dragon.position()),.6,.16,8)) {
            fail("gale strafe blocked");
            return;
         }

         if (age >= PUSHES[0] && age <= PUSHES[PUSHES.length-1] && dragon.distanceToSqr(target)>34*34) {
            fail("target left gust range");
            return;
         }
         for (int push : PUSHES) {
            if (age == push) {
               gust(dragon, level);
            }


         }
      }

      private static void gust(EnderDragon dragon, ServerLevel level) {
         DragonSkills.Frame frame = new DragonSkills.Frame(dragon);
         Vec3 origin = dragon.position().add(0.0, 2.0, 0.0);
         float damage = (float)BEDConfig.num(BEDConfig.DRAGON_WING_GALE_DAMAGE);
         double push = BEDConfig.num(BEDConfig.DRAGON_WING_GALE_PUSH);

         for (ServerPlayer player : level.players()) {
            if (DragonSkills.validTarget(player, level)) {
               Vec3 d = player.position().subtract(origin);
               Vec3 flat = new Vec3(d.x, 0.0, d.z);
               double dist = flat.length();
               if (!(dist > RANGE) && !(dist < 0.001) && !(Math.abs(d.y) > 20.0) && !(flat.scale(1.0 / dist).dot(frame.front) < HALF_CONE_COS)) {
                  Vec3 out = flat.normalize();
                  double near = 1.0 - Mth.clamp(dist / 24.0, 0.0, 1.0);
                  double strength = push * (0.25 + 0.75 * near);
                  DragonSkills.hurt(dragon, level, player, damage, new Vec3(out.x * strength, 0.45 + 0.55 * near, out.z * strength), false);
               }
            }
         }

         DragonEffects.shockwave(level,origin.add(frame.front.scale(3)),6,.52f);
         level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 6.0F, 0.5F);
         level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.HOSTILE, 4.0F, 0.6F);
         level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BREEZE_WHIRL, SoundSource.HOSTILE, 3.0F, 0.7F);
      }
   }
}
