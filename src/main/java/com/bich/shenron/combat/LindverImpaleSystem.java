package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.combat.LindverImpalePacket.Stage;
import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;


/**
 * Lindver Skill 11 (200 AI weight): collision-checked rush, ONE physical
 * spear thrust, exactly 60 WORLD ticks pinned to the spear, ONE hold hit,
 * Trauma status, then a real physics throw. The throw's bonus damage only
 * happens after an actual obstruction collision, never at max travel range.
 * This skill is NOT homing; rush direction is locked before takeoff.
 */
@EventBusSubscriber(modid = "shenronvoid")
public final class LindverImpaleSystem {
    public static final int SELECTION_WEIGHT = 200;
    public static final double RUSH_TICKS = 8.0D;
    private static final int HOLD_WORLD_TICKS = 60;
    private static final int TRAUMA_WORLD_TICKS = 160;
    private static final double MAX_RUSH = 17.0D;
    private static final double MIN_RUSH = 4.0D;
    private static final double RUSH_END_DISTANCE = 2.6D;
    private static final double SPEAR_REACH = 4.4D;
    private static final double THROW_SPEED = 1.42D;
    private static final double THROW_DISTANCE = 21.0D;
    private static final int THROW_MAX_TICKS = 43;

    private static final String PIN_CAST = "ShenronVoidLindverImpalePinnedCast";
    private static final String RELEASED = "ShenronVoidLindverImpaleReleased";
    private static final String RELEASE_AT = "ShenronVoidLindverImpaleReleaseAt";
    private static final String PREV_X = "ShenronVoidLindverImpaleThrowPreviousX";
    private static final String PREV_Y = "ShenronVoidLindverImpaleThrowPreviousY";
    private static final String PREV_Z = "ShenronVoidLindverImpaleThrowPreviousZ";
    private static final String ACTIVE = "ShenronVoidLindverImpaleActive";
    private static final String GRIPPED = "ShenronVoidLindverImpaleGripped";
    private static final String HOLD_START = "ShenronVoidLindverImpaleHoldStart";
    private static final String HOLD_HIT = "ShenronVoidLindverImpaleHoldHit";
    private static final String START_X = "ShenronVoidLindverImpaleStartX";
    private static final String START_Y = "ShenronVoidLindverImpaleStartY";
    private static final String START_Z = "ShenronVoidLindverImpaleStartZ";
    private static final String END_X = "ShenronVoidLindverImpaleEndX";
    private static final String END_Y = "ShenronVoidLindverImpaleEndY";
    private static final String END_Z = "ShenronVoidLindverImpaleEndZ";
    private static final String VICTIM = "ShenronVoidLindverImpaleVictim";
    private static final String DIRECTION_X = "ShenronVoidLindverImpaleDirectionX";
    private static final String DIRECTION_Z = "ShenronVoidLindverImpaleDirectionZ";
    private static final String CAST = "ShenronVoidLindverImpaleCast";
    private static final String HIT_CAST = "ShenronVoidLindverImpaleHitCast";
    private static final String PINNED_BY = "ShenronVoidLindverImpalePinnedBy";

    // Separate victim tags: the throw survives the caster finishing its move.
    private static final String THROWN_BY = "ShenronVoidLindverImpaleThrownBy";
    private static final String THROW_START = "ShenronVoidLindverImpaleThrowStartTick";
    private static final String THROW_EXPIRY = "ShenronVoidLindverImpaleThrowExpiry";
    private static final String THROW_X = "ShenronVoidLindverImpaleThrowX";
    private static final String THROW_Y = "ShenronVoidLindverImpaleThrowY";
    private static final String THROW_Z = "ShenronVoidLindverImpaleThrowZ";
    private static final String THROW_DIR_X = "ShenronVoidLindverImpaleThrowDirX";
    private static final String THROW_DIR_Z = "ShenronVoidLindverImpaleThrowDirZ";

    private LindverImpaleSystem() { }

    private record Rush(Vec3 start, Vec3 end, Vec3 forward) { }

    public static boolean isActive(LindverEntity boss) {
        return boss != null && boss.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity boss,
                                      LivingEntity target) {
        return LindverCombatController.canBeginLateSkill(level, boss, 11)
                && computeRush(level, boss, target) != null ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity boss,
                                LivingEntity target) {
        if (!LindverCombatController.canBeginLateSkill(level, boss, 11)) return false;
        Rush rush = computeRush(level, boss, target);
        if (rush == null) return false;
        CompoundTag data = boss.getPersistentData();
        save(data, rush.start(), START_X, START_Y, START_Z);
        save(data, rush.end(), END_X, END_Y, END_Z);
        data.putDouble(DIRECTION_X, rush.forward().x);
        data.putDouble(DIRECTION_Z, rush.forward().z);
        data.putUUID(VICTIM, target.getUUID());
        data.putInt(CAST, data.getInt(CAST) + 1);
        data.putBoolean(GRIPPED, false);
        data.putBoolean(RELEASED, false);
        data.putBoolean(HOLD_HIT, false);
        data.putBoolean(ACTIVE, true);
        boss.getNavigation().stop();
        boss.setDeltaMovement(Vec3.ZERO);
        boss.setCombatAnimationActive(true);
        boss.setLateSkillPose(LindverLateSkillRules.IMPALE_RUSH);
        boss.setNoGravity(true);
        LindverCombatController.lockLateFacing(boss, rush.forward());
        LindverRageSystem.onSkillCast(boss);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_2.value(), SoundSource.HOSTILE, 1.2F, 1.12F);
        LindverImpalePacket.emit(level, boss, data.getInt(CAST), target, Stage.RUSH, rush.start(), rush.forward());
        return true;
    }

    /** One update per Lindver server tick; hold duration uses world time. */
    public static void advance(ServerLevel level, LindverEntity boss,
                               LivingEntity target, double previous, double elapsed) {
        if (!isActive(boss)) return;
        if (!LindverMidSkillSupport.validCaster(level, boss, target)) { finish(boss); return; }
        CompoundTag data = boss.getPersistentData();
        if (data.getBoolean(RELEASED)) {
            if (com.bich.shenron.temporal.TemporalEntityTime.time(boss) - data.getLong(RELEASE_AT) >= 6L) finish(boss);
            return;
        }
        if (!data.getBoolean(GRIPPED)) {
            Vec3 start = read(data, START_X, START_Y, START_Z);
            Vec3 end = read(data, END_X, END_Y, END_Z);
            if (!valid(start) || !valid(end)) {
                finish(boss);
                return;
            }
            if (previous < RUSH_TICKS) {
                double t = Mth.clamp(elapsed / RUSH_TICKS, 0.0D, 1.0D);
                double eased = t * t * (3.0D - 2.0D * t);
                if (!moveSafely(level, boss, start.lerp(end, eased))) {
                    finish(boss);
                    return;
                }
            }
            if (previous < RUSH_TICKS && elapsed >= RUSH_TICKS) {
                LindverCombatController.recordNativeRelease(boss,11);
                thrust(level, boss, target);
                if (!data.getBoolean(GRIPPED)) finish(boss,true);
            }
            return;
        }

        if (!target.isAlive() || !ownsPin(boss, target) || !data.hasUUID(VICTIM)
                || !target.getUUID().equals(data.getUUID(VICTIM))
                || target.level() != boss.level()) {
            finish(boss);
            return;
        }
        long held = com.bich.shenron.temporal.TemporalEntityTime.time(boss) - data.getLong(HOLD_START);
        if (held < 0) { finish(boss); return; }
        if (!LindverLateSkillRules.holdFinished(held)) {
            Vec3 anchor = spearAnchor(boss, target, forward(data), held);
            if (!arenaAnchor(boss, target, anchor) || !victimPathClear(level, target, anchor)) {
                // A newly constructed wall never forces the captive inside it.
                finish(boss);
                return;
            }
            ShenronStunHandler.moveStunnedAnchor(target, anchor);
            target.fallDistance = 0.0F;
            boss.setDeltaMovement(Vec3.ZERO);
            boss.getNavigation().stop();
            if (LindverLateSkillRules.holdHit(held, data.getBoolean(HOLD_HIT))) {
                data.putBoolean(HOLD_HIT, true);
                float amount = (float) Math.min(Float.MAX_VALUE,
                        8.0D + 0.03D * Math.max(0.0D,
                                target.getMaxHealth() - target.getHealth()));
                if (hitPhysical(boss, target, amount)) {
                    LindverImpalePacket.emit(level, boss, data.getInt(CAST), target, Stage.PULSE,
                            target.getBoundingBox().getCenter(), forward(data));
                }
            }
            return;
        }
        launchThrown(level, boss, target, forward(data));
        // Do not let finish() zero the freshly thrown victim's velocity.
        data.putBoolean(GRIPPED, false);
        data.putBoolean(RELEASED, true);
        data.putLong(RELEASE_AT, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
        boss.setLateSkillPose(LindverLateSkillRules.IMPALE_THROW);
    }

    private static void thrust(ServerLevel level, LindverEntity boss,
                               LivingEntity target) {
        if (!LindverTacticalAI.isEnemy(level, boss, target)
                || target.isPassenger() || boss.distanceToSqr(target) > SPEAR_REACH * SPEAR_REACH
                || !boss.hasLineOfSight(target)) return;
        if (target.getPersistentData().hasUUID(PINNED_BY)) return;
        Vec3 face = forward(boss.getPersistentData());
        Vec3 forwardToVictim = target.position().subtract(boss.position());
        if (forwardToVictim.horizontalDistanceSqr() > 0.01D &&
                face.dot(new Vec3(forwardToVictim.x, 0.0D, forwardToVictim.z)
                        .normalize()) < 0.52D) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
        var motion = boss.getSecondaryMotion();
        var strike = CastingSockets.lindver(boss, "impale_rush", RUSH_TICKS, CastingSockets.Socket.WEAPON_TIP, yaw,
                motion.bodyPitch(1) * .24F - motion.longitudinalLoad(1) * .18F, motion.bodyRoll(1) * .24F, 0);
        Vec3 grip = strike.point().subtract(strike.axis().scale(com.bich.shenron.entity.LindverWeaponDefinition.NATIVE_TIP * boss.getScale()));
        var bounds = target.getBoundingBox();
        var reach = bounds.inflate(.65 * boss.getScale());
        Vec3 bladeContact = reach.contains(grip) ? grip : reach.clip(grip, strike.point()).orElse(null);
        CastingDebug.trace(boss, grip, strike.point(), .65 * boss.getScale());
        if (bladeContact == null || level.clip(new ClipContext(grip, bladeContact, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK) return;
        Vec3 anchor = spearAnchor(boss, target, face, 0);
        if (!arenaAnchor(boss, target, anchor) || !victimPathClear(level, target, anchor)) return;
        Vec3 contact = new Vec3(Math.clamp(bladeContact.x, bounds.minX, bounds.maxX),
                Math.clamp(bladeContact.y, bounds.minY, bounds.maxY),
                Math.clamp(bladeContact.z, bounds.minZ, bounds.maxZ));
        float amount = (float) Math.min(Float.MAX_VALUE,
                80.0D + 0.08D * Math.max(0.0D, target.getMaxHealth()));
        if (!hitPhysical(boss, target, amount)) return;
        rewardHit(boss, boss.getPersistentData().getInt(CAST));
        if (!target.isAlive()) {
            LindverImpalePacket.emit(level, boss, boss.getPersistentData().getInt(CAST), target, Stage.HIT, contact, face);
            return;
        }

        CompoundTag data = boss.getPersistentData();
        data.putBoolean(GRIPPED, true);
        data.putLong(HOLD_START, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
        data.putBoolean(HOLD_HIT, false);
        target.getPersistentData().putUUID(PINNED_BY, boss.getUUID());
        target.getPersistentData().putInt(PIN_CAST, data.getInt(CAST));
        boss.setNoGravity(false);
        boss.fallDistance = 0;
        boss.setLateSkillPose(LindverLateSkillRules.IMPALE_HOLD);
        AltarEffects.apply(boss, target, new MobEffectInstance(ModMobEffects.LINDVER_TRAUMA,
                TRAUMA_WORLD_TICKS, 0, false, true, true));
        ShenronStunHandler.stun(boss, target, HOLD_WORLD_TICKS + 2, 10);
        ShenronStunHandler.moveStunnedAnchor(target, anchor);
        target.fallDistance = 0.0F;
        LindverImpalePacket.emit(level, boss, data.getInt(CAST), target, Stage.PIN, contact, face);
        level.playSound(null, anchor.x, anchor.y, anchor.z,
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.4F, 0.73F);
    }

    private static Vec3 spearAnchor(LindverEntity boss, LivingEntity victim, Vec3 face, double held) {
        float yaw = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
        Vec3 tip = CastingSockets.impaleHoldTip(boss, held, yaw).point();
        // Pin taller targets lower on their body when centering them would place their feet in the floor.
        double contactHeight = Math.min(victim.getBbHeight() * .5, Math.max(0, tip.y - boss.getY()));
        return tip.subtract(0, contactHeight, 0);
    }

    private static void launchThrown(ServerLevel level, LindverEntity boss,
                                     LivingEntity victim, Vec3 direction) {
        if (!victim.isAlive() || direction.lengthSqr() < 0.99D) return;
        CompoundTag data = victim.getPersistentData();
        if (!ownsPin(boss, victim)) return;
        ShenronStunHandler.release(victim);
        data.remove(PINNED_BY);data.remove(PIN_CAST);
        // Cancel an older throw marker if this victim is impaled again.
        clearThrow(data);
        data.putUUID(THROWN_BY, boss.getUUID());
        data.putLong(THROW_START, com.bich.shenron.temporal.TemporalEntityTime.time(victim));
        data.putLong(THROW_EXPIRY, com.bich.shenron.temporal.TemporalEntityTime.time(victim) + THROW_MAX_TICKS);
        save(data, victim.position(), THROW_X, THROW_Y, THROW_Z);
        save(data, victim.position(), PREV_X, PREV_Y, PREV_Z);
        data.putDouble(THROW_DIR_X, direction.x);
        data.putDouble(THROW_DIR_Z, direction.z);
        victim.setDeltaMovement(direction.x * THROW_SPEED, 0.23D,
                direction.z * THROW_SPEED);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
        victim.fallDistance = 0.0F;
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.HOSTILE, 1.4F, 0.86F);
        LindverImpalePacket.emit(level, boss, boss.getPersistentData().getInt(CAST), victim, Stage.THROW,
                victim.getBoundingBox().getCenter(), victim.getDeltaMovement().normalize());
    }

    /** Collision is resolved after the thrown victim's OWN physics tick. */
    @SubscribeEvent
    public static void onThrownVictimTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity victim)
                || !(victim.level() instanceof ServerLevel level)) return;
        CompoundTag data = victim.getPersistentData();
        // A pin cannot persist after its caster disappears or changes mode.
        if (data.hasUUID(PINNED_BY)) {
            Entity pinOwner = level.getEntity(data.getUUID(PINNED_BY));
            if (!(pinOwner instanceof LindverEntity boss)
                    || !boss.isAlive() || !ownsPin(boss, victim)) {
                data.remove(PINNED_BY);data.remove(PIN_CAST);
                ShenronStunHandler.release(victim);
                LindverImpalePacket.endPin(level, victim);
            }
        }
        if (!data.hasUUID(THROWN_BY)) return;
        Entity found = level.getEntity(data.getUUID(THROWN_BY));
        if (!(found instanceof LindverEntity boss) || !boss.isAlive()
                || !victim.isAlive() || LindverCombatRules.timerExpired(
                com.bich.shenron.temporal.TemporalEntityTime.time(victim), data.getLong(THROW_EXPIRY))) {
            endThrow(level, victim);
            return;
        }
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(victim) - data.getLong(THROW_START);
        Vec3 from = read(data, THROW_X, THROW_Y, THROW_Z);
        if (age < 0 || !valid(from)) { endThrow(level, victim); return; }
        double traveled = Math.hypot(victim.getX() - from.x, victim.getZ() - from.z);

        Vec3 previousPosition = read(data, PREV_X, PREV_Y, PREV_Z);
        if (!valid(previousPosition)) { endThrow(level, victim); return; }
        AABB swept = victim.getBoundingBox().expandTowards(previousPosition.subtract(victim.position())).inflate(0.08D);
        if (!LindverMidSkillSupport.loaded(level, swept)) { endThrow(level, victim); return; }
        Vec3 previousCenter = previousPosition.add(0, victim.getBbHeight() * .5D, 0);
        Vec3 currentCenter = victim.getBoundingBox().getCenter();
        boolean collidedWithEntity = !level.getEntities(victim, swept, entity -> {
            if (!(entity instanceof LivingEntity) || !entity.isAlive() || entity == boss
                    || victim.isAlliedTo(entity)) return false;
            AABB collider = entity.getBoundingBox().inflate(victim.getBbWidth() * .5D + .08D,
                    victim.getBbHeight() * .5D + .08D, victim.getBbWidth() * .5D + .08D);
            return collider.contains(previousCenter) || collider.clip(previousCenter, currentCenter).isPresent();
        }).isEmpty();
        save(data, victim.position(), PREV_X, PREV_Y, PREV_Z);
        boolean obstructed = age >= 2 && (victim.horizontalCollision
                || victim.verticalCollision || victim.onGround() || collidedWithEntity);

        if (obstructed) {
            // Precisely one extra hit at a real obstacle, not on throw start
            // and not merely because the target traveled its full distance.
            ThrowContact collision = throwContact(level, victim, previousCenter,
                    new Vec3(data.getDouble(THROW_DIR_X), 0, data.getDouble(THROW_DIR_Z)));
            clearThrow(data);
            LindverImpalePacket.collision(level, victim, collision.point, collision.normal);
            float amount = (float) Math.min(Float.MAX_VALUE,
                    24.0D + 0.12D * Math.max(0.0D, victim.getHealth()));
            if (LindverTacticalAI.isEnemy(level, boss, victim))
                hitPhysical(boss, victim, amount);
            Vec3 point = victim.getBoundingBox().getCenter();
            level.playSound(null, point.x, point.y, point.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.2F, 0.9F);
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            return;
        }
        if (traveled >= THROW_DISTANCE) {
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            endThrow(level, victim);
            return;
        }
        if (age <= 2 && previousCenter.distanceToSqr(currentCenter) > .04)
            LindverImpalePacket.throwStep(level, victim);
        if (age <= THROW_MAX_TICKS) {
            Vec3 dir = new Vec3(data.getDouble(THROW_DIR_X), 0.0D,
                    data.getDouble(THROW_DIR_Z));
            double speed = Math.min(THROW_SPEED, THROW_DISTANCE - traveled);
            victim.setDeltaMovement(dir.x * speed,
                    Mth.clamp(victim.getDeltaMovement().y, -0.12D, 0.16D),
                    dir.z * speed);
            victim.hasImpulse = true;
            victim.hurtMarked = true;
        }
    }

    private record ThrowContact(Vec3 point, Vec3 normal) {}

    private static ThrowContact throwContact(ServerLevel level, LivingEntity victim, Vec3 previous, Vec3 direction) {
        AABB box = victim.getBoundingBox();
        Vec3 center = box.getCenter();
        Vec3 surface = center;
        Vec3 normal = direction.reverse();
        if (victim.horizontalCollision) {
            surface = center.add(direction.scale(victim.getBbWidth() * .5D + .08D));
        } else if (victim.onGround() || victim.verticalCollision) {
            boolean floor = victim.onGround() || previous.y >= center.y;
            surface = new Vec3(center.x, floor ? box.minY - .025 : box.maxY + .025, center.z);
            normal = new Vec3(0, floor ? 1 : -1, 0);
        }
        var contact = level.clip(new ClipContext(previous, surface, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, victim));
        return contact.getType() == HitResult.Type.MISS ? new ThrowContact(surface, normal)
                : new ThrowContact(contact.getLocation(), Vec3.atLowerCornerOf(contact.getDirection().getNormal()));
    }

    private static boolean hitPhysical(LindverEntity boss, LivingEntity target,
                                       float amount) {
        int oldIFrames = target.invulnerableTime;
        try {
            target.invulnerableTime = 0;
            return LindverCombatController.dealAttributedPhysicalDamage(boss, target, amount);
        } finally {
            target.invulnerableTime = Math.max(oldIFrames, target.invulnerableTime);
        }
    }

    private static void rewardHit(LindverEntity boss, int cast) {
        CompoundTag data = boss.getPersistentData();
        if (cast > 0 && data.getInt(CAST) == cast && data.getInt(HIT_CAST) != cast) {
            data.putInt(HIT_CAST, cast);
            LindverRageSystem.onSkillHit(boss);
        }
    }

    private static Rush computeRush(ServerLevel level, LindverEntity boss,
                                    LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) {
            Vec3 forward = target.position().subtract(boss.position()).multiply(1, 0, 1);
            if (forward.lengthSqr() < 0.001) forward = Vec3.directionFromRotation(0, boss.getYRot());
            forward = forward.normalize();
            return new Rush(boss.position(), target.position().subtract(forward.scale(RUSH_END_DISTANCE)), forward);
        }
        if (!LindverTacticalAI.isEnemy(level, boss, target) || isActive(boss)
                || !boss.onGround() || target.isPassenger()
                || target instanceof ShenronBossEntity
                || target.getPersistentData().hasUUID(PINNED_BY)
                || target.getBbWidth() > 2.2F || target.getBbHeight() > 3.2F
                || !boss.hasLineOfSight(target)) return null;
        double distance = boss.distanceTo(target);
        if (distance < MIN_RUSH || distance > MAX_RUSH) return null;
        Vec3 start = boss.position();
        Vec3 toTarget = target.position().subtract(start);
        Vec3 forward = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (forward.lengthSqr() < 0.1D) return null;
        forward = forward.normalize();
        // Compute this end point only once: this rush is not "Truy sát".
        Vec3 proposed = target.position().subtract(forward.scale(RUSH_END_DISTANCE));
        Vec3 scanFrom = proposed.add(0.0D, 0.35D, 0.0D);
        Vec3 scanTo = proposed.add(0.0D, -4.0D, 0.0D);
        if (!ChunkAvailability.hasChunk(level, BlockPos.containing(scanFrom))
                || !ChunkAvailability.hasChunk(level, BlockPos.containing(scanTo))) return null;
        HitResult floor = level.clip(new ClipContext(scanFrom, scanTo,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        if (floor.getType() == HitResult.Type.MISS) return null;
        Vec3 end = new Vec3(proposed.x, floor.getLocation().y + 0.035D, proposed.z);
        if (Math.abs(end.y - start.y) > 1.4D || !LindverMidSkillSupport.safeFloor(level, boss, end)) return null;
        int steps = Math.max(16, (int) Math.ceil(start.distanceTo(end) * 5.0D));
        for (int i = 1; i <= steps; i++) {
            Vec3 point = start.lerp(end, i / (double) steps);
            if (!ChunkAvailability.hasChunk(level, BlockPos.containing(point))
                    || !level.noCollision(boss,
                            boss.getBoundingBox().move(point.subtract(start)))) return null;
        }
        return new Rush(start, end, forward);
    }

    private static boolean moveSafely(ServerLevel level, LindverEntity boss, Vec3 end) {
        boolean moved = LindverMidSkillSupport.move(level, boss, end);
        boss.setDeltaMovement(Vec3.ZERO);
        return moved;
    }

    private static Vec3 forward(CompoundTag data) {
        Vec3 value = new Vec3(data.getDouble(DIRECTION_X), 0.0D,
                data.getDouble(DIRECTION_Z));
        return value.lengthSqr() < 0.01D ? Vec3.ZERO : value.normalize();
    }

    private static void save(CompoundTag data, Vec3 p, String x, String y, String z) {
        data.putDouble(x, p.x);
        data.putDouble(y, p.y);
        data.putDouble(z, p.z);
    }

    private static Vec3 read(CompoundTag data, String x, String y, String z) {
        return new Vec3(data.getDouble(x), data.getDouble(y), data.getDouble(z));
    }

    private static boolean valid(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }

    /** Release victim even when its target dies, a wall appears, or AI aborts. */
    public static void finish(LindverEntity boss) {
        finish(boss,false);
    }
    private static void finish(LindverEntity boss,boolean missedRush) {
        CompoundTag data = boss.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        LindverCombatController.recordNativeOutcome(boss,11,(missedRush||data.getBoolean(RELEASED)
                &&com.bich.shenron.temporal.TemporalEntityTime.time(boss)-data.getLong(RELEASE_AT)>=6L)
                &&boss.isAlive()&&!ShenronStunHandler.isStunned(boss));
        if (data.getBoolean(GRIPPED) && data.hasUUID(VICTIM)
                && boss.level() instanceof ServerLevel level
                && level.getEntity(data.getUUID(VICTIM)) instanceof LivingEntity captive) {
            if (ownsPin(boss, captive)) {
                captive.getPersistentData().remove(PINNED_BY);captive.getPersistentData().remove(PIN_CAST);
                ShenronStunHandler.release(captive);
                captive.setDeltaMovement(Vec3.ZERO);
                LindverImpalePacket.endPin(level, captive);
            }
        }
        boss.setCombatAnimationActive(false);
        boss.setLateSkillPose(LindverLateSkillRules.NONE);
        boss.setNoGravity(false);boss.fallDistance = 0;
        boss.setDeltaMovement(Vec3.ZERO);
        for (String key : new String[] {ACTIVE, GRIPPED, HOLD_START, HOLD_HIT, RELEASED, RELEASE_AT,
                START_X, START_Y, START_Z, END_X, END_Y, END_Z,
                VICTIM, DIRECTION_X, DIRECTION_Z}) data.remove(key);
    }

    private static void clearThrow(CompoundTag data) {
        for (String key : new String[] {THROWN_BY, THROW_START, THROW_EXPIRY,
                THROW_X, THROW_Y, THROW_Z, THROW_DIR_X, THROW_DIR_Z, PREV_X, PREV_Y, PREV_Z}) data.remove(key);
    }

    private static void endThrow(ServerLevel level, LivingEntity victim) {
        clearThrow(victim.getPersistentData());
        LindverImpalePacket.endThrow(level, victim);
    }

    public static boolean isRushing(LindverEntity boss) {
        return isActive(boss) && !boss.getPersistentData().getBoolean(GRIPPED)
                && !boss.getPersistentData().getBoolean(RELEASED);
    }
    private static boolean ownsPin(LindverEntity boss, LivingEntity victim) {
        CompoundTag data = boss.getPersistentData(), pin = victim.getPersistentData();
        return isActive(boss) && data.getBoolean(GRIPPED) && data.hasUUID(VICTIM)
                && data.getUUID(VICTIM).equals(victim.getUUID()) && pin.hasUUID(PINNED_BY)
                && LindverLateSkillRules.samePin(boss.getUUID(), pin.getUUID(PINNED_BY), data.getInt(CAST), pin.getInt(PIN_CAST));
    }
    private static boolean arenaAnchor(LindverEntity boss, LivingEntity victim, Vec3 to) {
        return com.bich.shenron.world.altar.AltarEncounter.affects(boss, victim)
                && com.bich.shenron.world.altar.AltarEncounter.fits(boss, victim.level(),
                        victim.getBoundingBox().expandTowards(to.subtract(victim.position())));
    }

    private static boolean victimPathClear(ServerLevel level, LivingEntity victim, Vec3 to) {
        if (!valid(to)) return false;
        Vec3 from = victim.position();AABB base = victim.getBoundingBox();
        if (!LindverMidSkillSupport.loaded(level, base.expandTowards(to.subtract(from)))) return false;
        int steps = Math.max(1, (int)Math.ceil(from.distanceTo(to) / .25D));
        if (steps > 64) return false;
        for (int i = 1; i <= steps; i++)
            if (!level.noCollision(victim, base.move(from.lerp(to, i / (double)steps).subtract(from)))) return false;
        return true;
    }
    public static void clearVictimOnLoad(LivingEntity victim) {
        LindverImpalePacket.forget(victim);
        CompoundTag data = victim.getPersistentData();
        if (data.hasUUID(PINNED_BY)) {
            data.remove(PINNED_BY);data.remove(PIN_CAST);ShenronStunHandler.release(victim);
        }
        clearThrow(data);
    }
    public static void victimRemoved(ServerLevel level, LivingEntity victim) {
        CompoundTag data = victim.getPersistentData();
        if (data.hasUUID(PINNED_BY) && level.getEntity(data.getUUID(PINNED_BY)) instanceof LindverEntity boss
                && ownsPin(boss, victim)) finish(boss);
        data.remove(PINNED_BY);data.remove(PIN_CAST);
        LindverImpalePacket.endPin(level, victim);
        endThrow(level, victim);
    }
}
