package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.joml.Vector3f;

/** Skill 13's charge/release/cleanup protocol. The released entity never stores a target. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverEnderDragonShadowSystem {
    public static final int SELECTION_WEIGHT = 100;
    public static final double RELEASE_TICK = 18.0D;
    private static final double SELECTION_RANGE = 64.0D;
    private static final String ACTIVE = "ShenronVoidLindverDragonShadowActive";
    private static final String SPAWNED = "ShenronVoidLindverDragonShadowSpawned";
    private static final String SHADOW_UUID = "ShenronVoidLindverDragonShadowUuid";
    private static final String DEADLINE = "ShenronVoidLindverDragonShadowDeadline";
    private static final String AIM_X = "ShenronVoidLindverShadowAimX";
    private static final String AIM_Y = "ShenronVoidLindverShadowAimY";
    private static final String AIM_Z = "ShenronVoidLindverShadowAimZ";
    private static final DustParticleOptions SHADOW_VIOLET =
            new DustParticleOptions(new Vector3f(0.32F, 0.04F, 0.52F), 1.7F);
    private static final DustParticleOptions CORE_VIOLET =
            new DustParticleOptions(new Vector3f(0.82F, 0.28F, 1.0F), 1.2F);

    private LindverEnderDragonShadowSystem() { }

    public static int selectionWeight(ServerLevel level, LindverEntity caster, LivingEntity target) {
        return caster != null && caster.isAlive() && !caster.isRemoved() && caster.level() == level
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= SELECTION_RANGE * SELECTION_RANGE
                && !isActive(caster) ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) <= 0) return false;
        CompoundTag data = caster.getPersistentData();
        clearTags(data);
        data.putBoolean(ACTIVE, true);
        data.putLong(DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(caster) + (long) RELEASE_TICK
                + LindverEnderDragonShadowEntity.MAX_LIFETIME + 20L);
        rememberDirection(data, caster, target);
        caster.getNavigation().stop();
        caster.setDeltaMovement(0.0D, caster.getDeltaMovement().y, 0.0D);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, caster.blockPosition(), SoundEvents.RESPAWN_ANCHOR_CHARGE,
                SoundSource.HOSTILE, 1.7F, 0.56F);
        return true;
    }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    private static boolean validCaster(ServerLevel level, LindverEntity caster) {
        return caster != null && caster.isAlive() && !caster.isRemoved() && caster.level() == level
                && !(caster.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(caster)) && !ShenronStunHandler.isStunned(caster)
                && LindverCombatController.getCurrentSkillId(caster) == 13;
    }

    public static boolean ownsActiveShadow(ServerLevel level, LindverEntity caster,
                                            LindverEnderDragonShadowEntity shadow) {
        if (!validCaster(level, caster) || !isActive(caster) || shadow.isRemoved()
                || shadow.isDissolving() || !shadow.isOwnedBy(caster)) return false;
        CompoundTag data = caster.getPersistentData();
        return data.hasUUID(SHADOW_UUID) && data.getUUID(SHADOW_UUID).equals(shadow.getUUID())
                && com.bich.shenron.temporal.TemporalEntityTime.time(caster) <= data.getLong(DEADLINE);
    }

    private static boolean validDirection(Vec3 direction) {
        return Double.isFinite(direction.x) && Double.isFinite(direction.y)
                && Double.isFinite(direction.z) && Double.isFinite(direction.lengthSqr())
                && direction.lengthSqr() > 1.0E-8D;
    }

    private static Vec3 rememberDirection(CompoundTag data, LindverEntity caster, LivingEntity target) {
        Vec3 direction = Vec3.ZERO;
        if (caster.level() instanceof ServerLevel level && LindverTacticalAI.isEnemy(level, caster, target)) {
            Vec3 origin = new Vec3(caster.getX(), caster.getY() + caster.getBbHeight() * 0.72D, caster.getZ());
            direction = target.getBoundingBox().getCenter()
                    .add(target.getDeltaMovement().scale(1.5D)).subtract(origin);
            if(LindverTacticalAI.adaptive(caster))direction=target.getBoundingBox().getCenter()
                    .add(LindverTacticalAI.boundedLead(target,1.5)).subtract(origin);
        }
        if (!validDirection(direction)) direction = new Vec3(
                data.getDouble(AIM_X), data.getDouble(AIM_Y), data.getDouble(AIM_Z));
        if (!validDirection(direction)) direction = caster.getLookAngle();
        if (!validDirection(direction)) direction = new Vec3(0.0D, 0.0D, 1.0D);
        direction = direction.normalize();
        if(LindverTacticalAI.adaptive(caster)){
            Vec3 previous=new Vec3(data.getDouble(AIM_X),data.getDouble(AIM_Y),data.getDouble(AIM_Z));
            if(!validDirection(previous))previous=caster.getLookAngle();
            if(validDirection(previous)){
                previous=previous.normalize();
                double angle=Math.acos(net.minecraft.util.Mth.clamp(previous.dot(direction),-1,1));
                double blend=angle<1e-6?1:Math.min(1,Math.toRadians(LindverSkillSelectionRules.AIM_TURN_DEGREES)/angle);
                Vec3 next=previous.lerp(direction,blend);if(validDirection(next))direction=next.normalize();
            }
        }
        data.putDouble(AIM_X, direction.x);
        data.putDouble(AIM_Y, direction.y);
        data.putDouble(AIM_Z, direction.z);
        return direction;
    }

    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                                double previous, double elapsed) {
        if (!isActive(caster)) return;
        CompoundTag data = caster.getPersistentData();
        if (!validCaster(level, caster) || !Double.isFinite(previous) || !Double.isFinite(elapsed)
                || com.bich.shenron.temporal.TemporalEntityTime.time(caster) > data.getLong(DEADLINE)) {
            finish(level, caster);
            return;
        }
        caster.getNavigation().stop();
        caster.setDeltaMovement(0.0D, caster.getDeltaMovement().y, 0.0D);
        if (!data.getBoolean(SPAWNED)) {
            // Aim is adjustable only while charging, including a tick that crosses the release boundary.
            Vec3 aim = rememberDirection(data, caster, target);
            float yaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
            caster.setYRot(yaw);
            caster.setYBodyRot(yaw);
            caster.setYHeadRot(yaw);
            if ((caster.tickCount & 1) == 0) emitCharge(level, caster, Math.min(elapsed, RELEASE_TICK));
            if (elapsed >= RELEASE_TICK) {
                // Set before spawning: a failed spawn cannot be retried or charge Rage again.
                data.putBoolean(SPAWNED, true);
                LindverEnderDragonShadowEntity shadow = LindverEnderDragonShadowEntity.launch(level, caster, aim);
                if (shadow == null) {
                    finish(level, caster);
                    return;
                }
                data.putUUID(SHADOW_UUID, shadow.getUUID());
                LindverCombatController.recordNativeRelease(caster,13);
                data.putLong(DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(caster) + LindverEnderDragonShadowEntity.MAX_LIFETIME);
                Vec3 release = shadow.position();
                if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.DRAGON_BREATH,
                        release.x, release.y, release.z, 64, 2.8D, 2.2D, 2.8D, 0.12D);
                if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        release.x, release.y, release.z, 40, 2.5D, 1.9D, 2.5D, 0.16D);
                level.playSound(null, shadow.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                        SoundSource.HOSTILE, 1.8F, 0.72F);
            }
        }
        if (data.getBoolean(SPAWNED)) {
            Entity found = data.hasUUID(SHADOW_UUID) ? level.getEntity(data.getUUID(SHADOW_UUID)) : null;
            if (!(found instanceof LindverEnderDragonShadowEntity shadow)
                    || !ownsActiveShadow(level, caster, shadow)) finish(level, caster);
        }
    }

    private static void emitCharge(ServerLevel level, LindverEntity caster, double elapsed) {
        double progress = Math.min(1.0D, elapsed / RELEASE_TICK);
        double centerY = caster.getY() + caster.getBbHeight() * 0.68D;
        double radius = 3.0D - progress * 2.35D;
        for (int i = 0; i < 6; i++) {
            double angle = elapsed * 0.34D + i * Math.PI / 3.0D;
            if (!caster.isPhaseFiveShadow()) level.sendParticles((i & 1) == 0 ? SHADOW_VIOLET : CORE_VIOLET,
                    caster.getX() + Math.cos(angle) * radius,
                    centerY + Math.sin(angle * 2.0D) * (1.05D - progress * 0.45D),
                    caster.getZ() + Math.sin(angle) * radius, 1, 0.05D, 0.05D, 0.05D, 0.0D);
        }
        if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.REVERSE_PORTAL, caster.getX(), centerY, caster.getZ(),
                6, radius * 0.5D, 0.7D, radius * 0.5D, 0.025D);
    }

    public static void onShadowFinished(LindverEntity caster, LindverEnderDragonShadowEntity shadow) {
        if (caster == null) return;
        CompoundTag data = caster.getPersistentData();
        // An old entity's late unload callback must never clear a newer cast.
        if (data.hasUUID(SHADOW_UUID) && data.getUUID(SHADOW_UUID).equals(shadow.getUUID())) {
            data.putBoolean(ACTIVE, false);
            data.remove(SHADOW_UUID);
            LindverCombatController.recordNativeOutcome(caster,13,caster.isAlive()&&!ShenronStunHandler.isStunned(caster));
        }
    }

    private static void clearTags(CompoundTag data) {
        data.remove(ACTIVE);
        data.remove(SPAWNED);
        data.remove(SHADOW_UUID);
        data.remove(DEADLINE);
        data.remove(AIM_X);
        data.remove(AIM_Y);
        data.remove(AIM_Z);
    }

    public static void finish(ServerLevel level, LindverEntity caster) {
        if (caster == null) return;
        CompoundTag data = caster.getPersistentData();
        Entity found = data.hasUUID(SHADOW_UUID) ? level.getEntity(data.getUUID(SHADOW_UUID)) : null;
        if(data.getBoolean(ACTIVE))LindverCombatController.recordNativeOutcome(caster,13,false);
        clearTags(data); // Invalidate ownership before any callback can re-enter combat.
        if (found instanceof LindverEnderDragonShadowEntity shadow && shadow.isOwnedBy(caster))
            shadow.beginDissolve();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLindverDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof LindverEntity caster
                && caster.level() instanceof ServerLevel level) finish(level, caster);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof LindverEnderDragonShadowEntity shadow) shadow.detachedFromLevel();
        if (event.getEntity() instanceof LindverEntity caster) {
            finish(level, caster);
            LindverCombatController.cancelEnderDragonShadow(caster);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LindverEntity caster)
            // Unsaved projectiles cannot be resumed from a saved attack mode, even in old worlds.
            LindverCombatController.cancelEnderDragonShadow(caster);
    }
}
