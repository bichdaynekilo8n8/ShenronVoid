package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Lindver Skill 11 (200 AI weight): collision-checked rush, ONE physical
 * spear thrust, exactly 60 WORLD ticks pinned to the spear, ONE hold hit,
 * Trauma status, then a real physics throw. The throw's bonus damage only
 * happens after an actual obstruction collision, never at max travel range.
 * This skill is NOT homing; rush direction is locked before takeoff.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverImpaleSystem {
    public static final int SELECTION_WEIGHT = 200;
    public static final double RUSH_TICKS = 8.0D;
    private static final int HOLD_WORLD_TICKS = 60;
    private static final int TRAUMA_WORLD_TICKS = 160;
    private static final int HOLD_DAMAGE_AT = 30;
    private static final double MAX_RUSH = 17.0D;
    private static final double MIN_RUSH = 4.0D;
    private static final double RUSH_END_DISTANCE = 2.6D;
    private static final double SPEAR_REACH = 4.4D;
    private static final double THROW_SPEED = 1.42D;
    private static final double THROW_DISTANCE = 21.0D;
    private static final int THROW_MAX_TICKS = 43;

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

    private static final DustParticleOptions CRIMSON = new DustParticleOptions(
            new Vector3f(0.88F, 0.14F, 0.27F), 1.35F);
    private static final DustParticleOptions SILVER = new DustParticleOptions(
            new Vector3f(0.89F, 0.84F, 1.0F), 1.0F);

    private LindverImpaleSystem() { }

    private record Rush(Vec3 start, Vec3 end, Vec3 forward) { }

    public static boolean isActive(LindverEntity boss) {
        return boss != null && boss.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity boss,
                                      LivingEntity target) {
        return computeRush(level, boss, target) == null ? 0 : SELECTION_WEIGHT;
    }

    public static boolean start(ServerLevel level, LindverEntity boss,
                                LivingEntity target) {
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
        data.putBoolean(HOLD_HIT, false);
        data.putBoolean(ACTIVE, true);
        boss.getNavigation().stop();
        boss.setDeltaMovement(Vec3.ZERO);
        boss.setCombatAnimationActive(true);
        boss.animateImpale();
        LindverRageSystem.onSkillCast(boss);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_2, SoundSource.HOSTILE, 1.2F, 1.12F);
        level.sendParticles(ParticleTypes.CLOUD,
                boss.getX(), boss.getY() + 1.0D, boss.getZ(),
                32, 0.7D, 0.6D, 0.7D, 0.09D);
        return true;
    }

    /** One update per Lindver server tick; hold duration uses world time. */
    public static void advance(ServerLevel level, LindverEntity boss,
                               LivingEntity target, double previous, double elapsed) {
        if (!isActive(boss)) return;
        CompoundTag data = boss.getPersistentData();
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
                if (boss.tickCount % 2 == 0) {
                    Vec3 at = boss.position().add(0.0D, 1.1D, 0.0D);
                    level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                            at.x, at.y, at.z, 3, 0.45D, 0.25D, 0.45D, 0.02D);
                    level.sendParticles(CRIMSON, at.x, at.y, at.z,
                            11, 0.38D, 0.45D, 0.38D, 0.04D);
                }
            }
            if (previous < RUSH_TICKS && elapsed >= RUSH_TICKS) {
                thrust(level, boss, target);
                if (!data.getBoolean(GRIPPED)) finish(boss);
            }
            return;
        }

        if (!target.isAlive() || !data.hasUUID(VICTIM)
                || !target.getUUID().equals(data.getUUID(VICTIM))
                || target.level() != boss.level()) {
            finish(boss);
            return;
        }
        long held = level.getGameTime() - data.getLong(HOLD_START);
        if (held < HOLD_WORLD_TICKS) {
            Vec3 anchor = spearAnchor(boss, target, forward(data));
            if (!valid(anchor) || !level.hasChunkAt(BlockPos.containing(anchor))
                    || !level.noCollision(target,
                            target.getBoundingBox().move(anchor.subtract(target.position())))) {
                // A newly constructed wall never forces the captive inside it.
                finish(boss);
                return;
            }
            ShenronStunHandler.moveStunnedAnchor(target, anchor);
            target.fallDistance = 0.0F;
            boss.setDeltaMovement(Vec3.ZERO);
            boss.getNavigation().stop();
            if (!data.getBoolean(HOLD_HIT) && held >= HOLD_DAMAGE_AT) {
                data.putBoolean(HOLD_HIT, true);
                float amount = (float) Math.min(Float.MAX_VALUE,
                        8.0D + 0.03D * Math.max(0.0D,
                                target.getMaxHealth() - target.getHealth()));
                hitPhysical(boss, target, amount);
            }
            if (boss.tickCount % 3 == 0) {
                Vec3 at = target.getBoundingBox().getCenter();
                level.sendParticles(CRIMSON, at.x, at.y, at.z,
                        9, 0.38D, 0.55D, 0.38D, 0.018D);
                level.sendParticles(SILVER, at.x, at.y, at.z,
                        4, 0.22D, 0.4D, 0.22D, 0.01D);
            }
            return;
        }
        launchThrown(level, boss, target, forward(data));
        // Do not let finish() zero the freshly thrown victim's velocity.
        data.putBoolean(GRIPPED, false);
        finish(boss);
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
        Vec3 anchor = spearAnchor(boss, target, face);
        if (!level.hasChunkAt(BlockPos.containing(anchor))
                || !level.noCollision(target,
                        target.getBoundingBox().move(anchor.subtract(target.position())))) return;
        float amount = (float) Math.min(Float.MAX_VALUE,
                80.0D + 0.08D * Math.max(0.0D, target.getMaxHealth()));
        if (!hitPhysical(boss, target, amount)) return;
        rewardHit(boss, boss.getPersistentData().getInt(CAST));
        if (!target.isAlive()) return;

        CompoundTag data = boss.getPersistentData();
        data.putBoolean(GRIPPED, true);
        data.putLong(HOLD_START, level.getGameTime());
        data.putBoolean(HOLD_HIT, false);
        target.getPersistentData().putUUID(PINNED_BY, boss.getUUID());
        target.addEffect(new MobEffectInstance(ModMobEffects.LINDVER_TRAUMA,
                TRAUMA_WORLD_TICKS, 0, false, true, true));
        ShenronStunHandler.stun(target, HOLD_WORLD_TICKS + 2, 10);
        ShenronStunHandler.moveStunnedAnchor(target, anchor);
        target.fallDistance = 0.0F;
        level.sendParticles(ParticleTypes.CRIT,
                anchor.x, anchor.y + target.getBbHeight() * 0.5D, anchor.z,
                25, 0.5D, 0.55D, 0.5D, 0.12D);
        level.playSound(null, anchor.x, anchor.y, anchor.z,
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.4F, 0.73F);
    }

    private static Vec3 spearAnchor(LindverEntity boss, LivingEntity victim,
                                    Vec3 face) {
        // 2.35 blocks in front of the chest; the victim's center sits at the
        // same height as the thrusting weapon, not inside Lindver's own body.
        return boss.position().add(face.scale(2.35D + victim.getBbWidth() * 0.08D))
                .add(0.0D, 0.52D, 0.0D);
    }

    private static void launchThrown(ServerLevel level, LindverEntity boss,
                                     LivingEntity victim, Vec3 direction) {
        if (!victim.isAlive() || direction.lengthSqr() < 0.99D) return;
        ShenronStunHandler.release(victim);
        CompoundTag data = victim.getPersistentData();
        if (data.hasUUID(PINNED_BY) && data.getUUID(PINNED_BY).equals(boss.getUUID()))
            data.remove(PINNED_BY);
        // Cancel an older throw marker if this victim is impaled again.
        clearThrow(data);
        data.putUUID(THROWN_BY, boss.getUUID());
        data.putLong(THROW_START, level.getGameTime());
        data.putLong(THROW_EXPIRY, level.getGameTime() + THROW_MAX_TICKS);
        save(data, victim.position(), THROW_X, THROW_Y, THROW_Z);
        data.putDouble(THROW_DIR_X, direction.x);
        data.putDouble(THROW_DIR_Z, direction.z);
        victim.setDeltaMovement(direction.x * THROW_SPEED, 0.23D,
                direction.z * THROW_SPEED);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
        victim.fallDistance = 0.0F;
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.HOSTILE, 1.4F, 0.86F);
        level.sendParticles(ParticleTypes.CLOUD,
                victim.getX(), victim.getY() + 0.9D, victim.getZ(),
                18, 0.38D, 0.48D, 0.38D, 0.08D);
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
                    || !boss.isAlive() || !isActive(boss)) {
                data.remove(PINNED_BY);
                ShenronStunHandler.release(victim);
            }
        }
        if (!data.hasUUID(THROWN_BY)) return;
        Entity found = level.getEntity(data.getUUID(THROWN_BY));
        if (!(found instanceof LindverEntity boss) || !boss.isAlive()
                || !victim.isAlive() || LindverCombatRules.timerExpired(
                level.getGameTime(), data.getLong(THROW_EXPIRY))) {
            clearThrow(data);
            return;
        }
        long age = level.getGameTime() - data.getLong(THROW_START);
        Vec3 from = read(data, THROW_X, THROW_Y, THROW_Z);
        double traveled = Math.hypot(victim.getX() - from.x, victim.getZ() - from.z);

        boolean collidedWithEntity = !level.getEntities(victim,
                victim.getBoundingBox().inflate(0.08D), entity ->
                        entity.isAlive() && entity != boss
                        && !victim.isAlliedTo(entity)).isEmpty();
        boolean obstructed = age >= 2 && (victim.horizontalCollision
                || victim.verticalCollision || victim.onGround() || collidedWithEntity);

        if (obstructed) {
            // Precisely one extra hit at a real obstacle, not on throw start
            // and not merely because the target traveled its full distance.
            clearThrow(data);
            float amount = (float) Math.min(Float.MAX_VALUE,
                    24.0D + 0.12D * Math.max(0.0D, victim.getHealth()));
            if (LindverTacticalAI.isEnemy(level, boss, victim))
                hitPhysical(boss, victim, amount);
            Vec3 point = victim.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.EXPLOSION,
                    point.x, point.y, point.z, 5, 0.45D, 0.4D, 0.45D, 0.04D);
            level.sendParticles(CRIMSON, point.x, point.y, point.z,
                    38, 0.7D, 0.65D, 0.7D, 0.09D);
            level.playSound(null, point.x, point.y, point.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.2F, 0.9F);
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            return;
        }
        if (traveled >= THROW_DISTANCE) {
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            clearThrow(data);
            return;
        }
        if (age <= THROW_MAX_TICKS) {
            Vec3 dir = new Vec3(data.getDouble(THROW_DIR_X), 0.0D,
                    data.getDouble(THROW_DIR_Z));
            double speed = Math.min(THROW_SPEED, THROW_DISTANCE - traveled);
            victim.setDeltaMovement(dir.x * speed,
                    Mth.clamp(victim.getDeltaMovement().y, -0.12D, 0.16D),
                    dir.z * speed);
            victim.hasImpulse = true;
            victim.hurtMarked = true;
            if (age % 2 == 0)
                level.sendParticles(CRIMSON, victim.getX(), victim.getY() + 1.0D,
                        victim.getZ(), 8, 0.25D, 0.3D, 0.25D, 0.015D);
        }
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
        if (!level.hasChunkAt(BlockPos.containing(scanFrom))
                || !level.hasChunkAt(BlockPos.containing(scanTo))) return null;
        HitResult floor = level.clip(new ClipContext(scanFrom, scanTo,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        if (floor.getType() == HitResult.Type.MISS) return null;
        Vec3 end = new Vec3(proposed.x, floor.getLocation().y + 0.035D, proposed.z);
        if (Math.abs(end.y - start.y) > 1.4D) return null;
        int steps = Math.max(16, (int) Math.ceil(start.distanceTo(end) * 5.0D));
        for (int i = 1; i <= steps; i++) {
            Vec3 point = start.lerp(end, i / (double) steps);
            if (!level.hasChunkAt(BlockPos.containing(point))
                    || !level.noCollision(boss,
                            boss.getBoundingBox().move(point.subtract(start)))) return null;
        }
        return new Rush(start, end, forward);
    }

    private static boolean moveSafely(ServerLevel level, LindverEntity boss, Vec3 end) {
        if (!valid(end)) return false;
        Vec3 from = boss.position();
        int steps = Math.max(1, (int) Math.ceil(from.distanceTo(end) * 5.0D));
        for (int i = 1; i <= steps; i++) {
            Vec3 next = from.lerp(end, i / (double) steps);
            AABB box = boss.getBoundingBox().move(next.subtract(boss.position()));
            if (!level.hasChunkAt(BlockPos.containing(next))
                    || !level.noCollision(boss, box)) return false;
            boss.setPos(next.x, next.y, next.z);
        }
        boss.setDeltaMovement(Vec3.ZERO);
        return true;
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
        CompoundTag data = boss.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        if (data.getBoolean(GRIPPED) && data.hasUUID(VICTIM)
                && boss.level() instanceof ServerLevel level
                && level.getEntity(data.getUUID(VICTIM)) instanceof LivingEntity captive) {
            if (captive.getPersistentData().hasUUID(PINNED_BY)
                    && captive.getPersistentData().getUUID(PINNED_BY).equals(boss.getUUID()))
                captive.getPersistentData().remove(PINNED_BY);
            ShenronStunHandler.release(captive);
            captive.setDeltaMovement(Vec3.ZERO);
        }
        boss.setCombatAnimationActive(false);
        boss.setDeltaMovement(Vec3.ZERO);
        for (String key : new String[] {ACTIVE, GRIPPED, HOLD_START, HOLD_HIT,
                START_X, START_Y, START_Z, END_X, END_Y, END_Z,
                VICTIM, DIRECTION_X, DIRECTION_Z}) data.remove(key);
    }

    private static void clearThrow(CompoundTag data) {
        for (String key : new String[] {THROWN_BY, THROW_START, THROW_EXPIRY,
                THROW_X, THROW_Y, THROW_Z, THROW_DIR_X, THROW_DIR_Z}) data.remove(key);
    }

    @SubscribeEvent
    public static void onLindverDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && isActive(boss))
            finish(boss);
    }
}
