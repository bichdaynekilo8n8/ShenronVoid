package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Skill 18 owns its own visual timeline. Combat remains on the Goal's existing work ticks. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronPhase5InjuryPunch {
    private static final Map<ShenronBossEntity, Charge> CHARGES = new WeakHashMap<>();
    private record Charge(UUID cast, int elapsed, Vec3 fist, Vec3 forward, long tick) {
        void send(ServerLevel level, ShenronBossEntity boss, InjuryPunchPacket.Cue cue) {
            InjuryPunchPacket.send(level, boss, cast, cue, elapsed, fist, forward, Vec3.ZERO);
        }
    }

    private ShenronPhase5InjuryPunch() { }

    public static void tick(ServerLevel level, ShenronBossEntity boss, LivingEntity target, int elapsed) {
        if (!boss.canUseFullPhase5Skills() || boss.isAwakening() || !boss.isAlive()) return;
        if (elapsed < ShenronInjuryRules.CHARGE_TICKS) pull(level, boss);
        if (elapsed < ShenronInjuryRules.IMPACT_TICK) {
            if (elapsed % 4 == 0 || elapsed >= ShenronInjuryRules.CHARGE_TICKS)
                charge(level, boss, elapsed);
            return;
        }
        if (elapsed != ShenronInjuryRules.IMPACT_TICK) return;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"INJURY_PUNCH");
        Vec3 forward = boss.getLookAngle();
        Vec3 fist = CastingSockets.shenron(boss, "injury_punch", elapsed, CastingSockets.Socket.FIST).point();
        Vec3 attackOrigin = CastingSockets.shenron(boss, "injury_punch", elapsed, CastingSockets.Socket.CHEST).point();
        var charge = CHARGES.remove(boss);
        UUID cast = charge == null ? UUID.randomUUID() : charge.cast;
        var bounds = target == null ? null : target.getBoundingBox();
        Vec3 previousFist = CastingSockets.shenron(boss, "injury_punch", elapsed - 1, CastingSockets.Socket.FIST).point();
        double fistRadius = .15 * boss.getScale();
        Vec3 swept = bounds == null ? null : bounds.inflate(fistRadius).clip(previousFist, fist).orElse(null);
        boolean direct = swept != null && clear(level, boss, previousFist, swept)
                && clear(level, boss, swept, bounds.getCenter());
        Vec3 contact = bounds == null ? null : new Vec3(
                Math.clamp(direct ? swept.x : fist.x, bounds.minX, bounds.maxX),
                Math.clamp(direct ? swept.y : fist.y, bounds.minY, bounds.maxY),
                Math.clamp(direct ? swept.z : fist.z, bounds.minZ, bounds.maxZ));
        CastingDebug.trace(boss, previousFist, fist, fistRadius);
        CastingDebug.trace(boss, fist, contact, 0);
        // Existing Injury can amplify this hit. The newly earned stack follows the hit.
        boolean hit = bounds != null && ShenronPhase5AbsoluteAnnihilation.distanceSquaredToBox(
                        attackOrigin, bounds) <= ShenronInjuryRules.REACH * ShenronInjuryRules.REACH
                && (!boss.usesPhase5Tactics() || forward.dot(bounds.getCenter().subtract(attackOrigin).normalize())
                        >= Math.cos(ShenronInjuryRules.HIT_HALF_ANGLE))
                && clear(level, boss, attackOrigin, fist) && (direct || clear(level, boss, fist, contact))
                && ShenronCombatDamage.hitInjuryPunch(boss, target);
        if (hit) {
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"INJURY_PUNCH",target);
            ShenronInjuryEffect.apply(boss, target, ShenronInjuryRules.EFFECT_TICKS);
            InjuryPunchPacket.send(level, boss, cast, InjuryPunchPacket.Cue.HIT, elapsed, fist, forward, contact);
        } else {
            InjuryPunchPacket.send(level, boss, cast, InjuryPunchPacket.Cue.MISS, elapsed, fist, forward, Vec3.ZERO);
        }
    }

    private static boolean clear(ServerLevel level, ShenronBossEntity boss, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.MISS;
    }

    private static void charge(ServerLevel level, ShenronBossEntity boss, int elapsed) {
        var previous = CHARGES.get(boss);
        UUID cast = previous == null || elapsed < previous.elapsed ? UUID.randomUUID() : previous.cast;
        Vec3 forward = boss.getLookAngle();
        var charge = new Charge(cast, elapsed, CastingSockets.shenron(boss, "injury_punch", elapsed, CastingSockets.Socket.FIST).point(),
                forward, level.getGameTime());
        CHARGES.put(boss, charge);
        charge.send(level, boss, InjuryPunchPacket.Cue.CHARGE);
    }

    public static void cancel(ShenronBossEntity boss) {
        var charge = CHARGES.remove(boss);
        if (charge != null && boss.level() instanceof ServerLevel level)
            charge.send(level, boss, InjuryPunchPacket.Cue.CANCEL);
    }

    @SubscribeEvent
    public static void heartbeat(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() % InjuryPunchPacket.IDLE_SYNC != 0) return;
        var iterator = CHARGES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var boss = entry.getKey();
            if (boss.level() != level) continue;
            var charge = entry.getValue();
            if (!boss.isAlive() || boss.isRemoved() || boss.isAwakening() || !boss.canUseFullPhase5Skills()) {
                charge.send(level, boss, InjuryPunchPacket.Cue.CANCEL);
                iterator.remove();
            } else if (level.getGameTime() - charge.tick >= InjuryPunchPacket.IDLE_SYNC) {
                charge.send(level, boss, InjuryPunchPacket.Cue.CHARGE);
            }
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof ShenronBossEntity boss) cancel(boss);
    }

    private static void pull(ServerLevel level, ShenronBossEntity boss) {
        double radius = ShenronInjuryRules.PULL_RADIUS;
        Vec3 center = boss.position().add(0, .8, 0);
        // Living mobs, dropped items and projectiles are all movable entities; the caster/allies are excluded.
        for (Entity entity : level.getEntities(boss, boss.getBoundingBox().inflate(radius),
                e -> !e.isRemoved() && !e.isSpectator() && !e.isPassenger() && !boss.isAlliedTo(e)
                        && AltarEncounter.affects(boss, e))) {
            if (entity instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (boss.distanceToSqr(entity) > radius * radius || !boss.hasLineOfSight(entity)) continue;
            Vec3 delta = center.subtract(entity.position());
            double distance = delta.length();
            if (distance < 1.6) continue;
            Vec3 old = entity.getDeltaMovement();
            Vec3 velocity = old.add(delta.scale(Math.min(.095, (distance - 1.6) * .018) / distance));
            double horizontal = velocity.horizontalDistance();
            if (horizontal > .55) velocity = new Vec3(velocity.x * .55 / horizontal, velocity.y, velocity.z * .55 / horizontal);
            entity.setDeltaMovement(new Vec3(velocity.x, Math.max(-.25, Math.min(.22, velocity.y)), velocity.z));
            entity.hurtMarked = true;
        }
    }
}
