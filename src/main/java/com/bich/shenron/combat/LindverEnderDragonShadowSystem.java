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
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.joml.Vector3f;

/**
 * Lindver Skill 13 (100 points): a telegraphed, fixed-vector Ender Dragon
 * shadow. The visual flies exactly 64 blocks, ignores terrain collision and
 * owns the swept hit test; the controller only owns selection and timing.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverEnderDragonShadowSystem {
    public static final int SELECTION_WEIGHT = 100;
    public static final double RELEASE_TICK = 18.0D;
    public static final double FINISH_TICK = 82.0D;

    private static final double SELECTION_RANGE = 64.0D;
    private static final String ACTIVE = "ShenronVoidLindverDragonShadowActive";
    private static final String SPAWNED = "ShenronVoidLindverDragonShadowSpawned";
    private static final String SHADOW_UUID = "ShenronVoidLindverDragonShadowUuid";
    private static final DustParticleOptions SHADOW_VIOLET =
            new DustParticleOptions(new Vector3f(0.32F, 0.04F, 0.52F), 1.7F);
    private static final DustParticleOptions CORE_VIOLET =
            new DustParticleOptions(new Vector3f(0.82F, 0.28F, 1.0F), 1.2F);

    private LindverEnderDragonShadowSystem() { }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        return LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= SELECTION_RANGE * SELECTION_RANGE
                && !isActive(caster) ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (selectionWeight(level, caster, target) <= 0) return false;
        CompoundTag data = caster.getPersistentData();
        data.putBoolean(ACTIVE, true);
        data.putBoolean(SPAWNED, false);
        data.remove(SHADOW_UUID);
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

    public static void advance(ServerLevel level, LindverEntity caster,
                               LivingEntity target, double previous, double elapsed) {
        if (!isActive(caster)) return;
        CompoundTag data = caster.getPersistentData();
        caster.getNavigation().stop();
        caster.setDeltaMovement(0.0D, caster.getDeltaMovement().y, 0.0D);

        if (elapsed <= RELEASE_TICK) {
            float yaw = LindverTacticalAI.aimAt(caster, target, 1.5D, false);
            caster.setYRot(yaw);
            caster.setYBodyRot(yaw);
            caster.setYHeadRot(yaw);
            emitCharge(level, caster, elapsed);
        }

        if (previous < RELEASE_TICK && elapsed >= RELEASE_TICK
                && !data.getBoolean(SPAWNED)) {
            data.putBoolean(SPAWNED, true);
            Vec3 origin = new Vec3(caster.getX(),
                    caster.getY() + caster.getBbHeight() * 0.72D, caster.getZ());
            Vec3 targetPoint = target.getBoundingBox().getCenter()
                    .add(target.getDeltaMovement().scale(1.5D));
            Vec3 direction = targetPoint.subtract(origin);
            if (direction.lengthSqr() < 0.01D) direction = caster.getLookAngle();
            LindverEnderDragonShadowEntity shadow =
                    LindverEnderDragonShadowEntity.launch(level, caster, direction);
            if (shadow == null) {
                data.putBoolean(ACTIVE, false);
                return;
            }
            data.putUUID(SHADOW_UUID, shadow.getUUID());
            Vec3 release = shadow.position();
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    release.x, release.y, release.z, 120,
                    2.8D, 2.2D, 2.8D, 0.18D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    release.x, release.y, release.z, 90,
                    2.5D, 1.9D, 2.5D, 0.22D);
            level.playSound(null, shadow.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                    SoundSource.HOSTILE, 1.8F, 0.72F);
        }

        if (data.hasUUID(SHADOW_UUID)) {
            Entity found = level.getEntity(data.getUUID(SHADOW_UUID));
            if (!(found instanceof LindverEnderDragonShadowEntity)
                    || found.isRemoved()) data.putBoolean(ACTIVE, false);
        }
        // The projectile owns the 64-block endpoint and calls onShadowFinished.
        // A controller timer could despawn it early when Lindver is accelerated.
    }

    private static void emitCharge(ServerLevel level, LindverEntity caster,
                                   double elapsed) {
        double progress = Math.min(1.0D, elapsed / RELEASE_TICK);
        double centerY = caster.getY() + caster.getBbHeight() * 0.68D;
        double radius = 3.0D - progress * 2.35D;
        for (int i = 0; i < 9; i++) {
            double angle = elapsed * 0.34D + i * Math.PI * 2.0D / 9.0D;
            double x = caster.getX() + Math.cos(angle) * radius;
            double y = centerY + Math.sin(angle * 2.0D) * (1.05D - progress * 0.45D);
            double z = caster.getZ() + Math.sin(angle) * radius;
            level.sendParticles((i & 1) == 0 ? SHADOW_VIOLET : CORE_VIOLET,
                    x, y, z, 1, 0.05D, 0.05D, 0.05D, 0.0D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    x, y, z, 2, 0.08D, 0.08D, 0.08D, 0.035D);
        }
        if (((int) elapsed & 3) == 0) {
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    caster.getX(), centerY, caster.getZ(), 16,
                    0.75D, 0.75D, 0.75D, 0.045D);
        }
    }

    public static void onShadowFinished(LindverEntity caster,
                                        LindverEnderDragonShadowEntity shadow) {
        if (caster == null) return;
        CompoundTag data = caster.getPersistentData();
        if (!data.hasUUID(SHADOW_UUID)
                || data.getUUID(SHADOW_UUID).equals(shadow.getUUID())) {
            data.putBoolean(ACTIVE, false);
            data.remove(SHADOW_UUID);
        }
    }

    public static void finish(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (data.hasUUID(SHADOW_UUID)) {
            Entity found = level.getEntity(data.getUUID(SHADOW_UUID));
            if (found instanceof LindverEnderDragonShadowEntity shadow
                    && shadow.isOwnedBy(caster)) shadow.discard();
        }
        data.remove(ACTIVE);
        data.remove(SPAWNED);
        data.remove(SHADOW_UUID);
    }

    /** Cancels only vanilla multipart-dragon contact; the skill's real hit is Lindver-attributed. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void cancelVanillaShadowDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof LindverEnderDragonShadowEntity
                || event.getSource().getDirectEntity()
                instanceof LindverEnderDragonShadowEntity) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLindverDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof LindverEntity caster
                && caster.level() instanceof ServerLevel level) finish(level, caster);
    }
}
