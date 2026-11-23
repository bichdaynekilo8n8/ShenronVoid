package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.ThroatGrabOptions;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Server-side tracking for Phase 3's 18-24 block throw and one-time impact. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronThrowCollisionHandler {
    private static final String OWNER = "ShenronThrownBy";
    private static final String EXPIRES = "ShenronThrowExpires";
    private static final String FROM_X = "ShenronThrowFromX";
    private static final String FROM_Z = "ShenronThrowFromZ";
    private static final String VECTOR_X = "ShenronThrowVectorX";
    private static final String VECTOR_Z = "ShenronThrowVectorZ";
    private static final String DISTANCE = "ShenronThrowDistance";

    private ShenronThrowCollisionHandler() {}

    public static void launch(ShenronBossEntity boss, LivingEntity victim,
                              Vec3 horizontalDirection, double distance) {
        if (!(boss.level() instanceof ServerLevel level) || !boss.hasAdvancedCombatSkills()
                || !boss.isValidCombatTarget(victim)) return;
        Vec3 direction = new Vec3(horizontalDirection.x, 0.0D, horizontalDirection.z);
        if (direction.lengthSqr() < 0.001D) return;
        direction = direction.normalize();
        Vec3 impulse = new Vec3(direction.x * 1.35D, 0.15D, direction.z * 1.35D);
        if (!AltarEncounter.fits(boss, level, victim.getBoundingBox().expandTowards(impulse))) return;
        distance = Math.max(18.0D, Math.min(24.0D, distance));
        CompoundTag data = victim.getPersistentData();
        data.putUUID(OWNER, boss.getUUID());
        data.putLong(EXPIRES, com.bich.shenron.temporal.TemporalEntityTime.time(victim) + 50L);
        data.putDouble(FROM_X, victim.getX());
        data.putDouble(FROM_Z, victim.getZ());
        data.putDouble(VECTOR_X, direction.x);
        data.putDouble(VECTOR_Z, direction.z);
        data.putDouble(DISTANCE, distance);
        victim.setDeltaMovement(impulse);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
        victim.fallDistance = 0.0F;
    }

    @SubscribeEvent
    public static void afterEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity victim)
                || !(victim.level() instanceof ServerLevel level)) return;
        CompoundTag data = victim.getPersistentData();
        if (!data.hasUUID(OWNER)) return;

        Entity owner = level.getEntity(data.getUUID(OWNER));
        if (!(owner instanceof ShenronBossEntity boss) || !boss.isAlive()
                || !boss.hasAdvancedCombatSkills() || !boss.isValidCombatTarget(victim)
                || LindverCombatRules.timerExpired(
                com.bich.shenron.temporal.TemporalEntityTime.time(victim), data.getLong(EXPIRES))) {
            clear(data);
            return;
        }

        double dx = victim.getX() - data.getDouble(FROM_X);
        double dz = victim.getZ() - data.getDouble(FROM_Z);
        double travelled = Math.sqrt(dx * dx + dz * dz);
        double maximumDistance = data.getDouble(DISTANCE);

        // Walls, ceilings, floors and other solid entities are obstructions.
        boolean hitOtherEntity = !level.getEntities(victim,
                victim.getBoundingBox().inflate(0.10D), other ->
                        other.isAlive() && other != boss
                        && !(other instanceof ShenronBossEntity)).isEmpty();
        if (victim.horizontalCollision || victim.verticalCollision || hitOtherEntity) {
            ShenronCombatDamage.hitPhase3ThrowCollision(boss, victim);
            // Visual impact comes only from real obstacle collision, never
            // simply from the 18-24 block throw-distance limit.
            Vec3 contact = victim.position().add(0.0D,
                    victim.getBbHeight() * 0.35D, 0.0D);
            level.sendParticles(new ThroatGrabOptions(boss.getId(), victim.getId(),
                            ThroatGrabOptions.IMPACT),
                    contact.x, contact.y, contact.z,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            BlockPos wall = BlockPos.containing(contact.x + data.getDouble(VECTOR_X) * 0.4D,
                    contact.y, contact.z + data.getDouble(VECTOR_Z) * 0.4D);
            BlockState debris = level.getBlockState(wall);
            if (debris.isAir()) {
                debris = level.getBlockState(victim.blockPosition().below());
            }
            if (!debris.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, debris),
                        contact.x, contact.y, contact.z,
                        12, 0.3D, 0.2D, 0.3D, 0.07D);
            }
            level.sendParticles(ParticleTypes.POOF, contact.x, contact.y, contact.z,
                    8, 0.26D, 0.23D, 0.26D, 0.035D);
            level.playSound(null, contact.x, contact.y, contact.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.9F, 1.35F);
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            clear(data);
            return;
        }

        if (travelled >= maximumDistance - 0.05D) {
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            clear(data);
            return;
        }

        double speed = Math.min(1.35D, maximumDistance - travelled);
        Vec3 impulse = new Vec3(data.getDouble(VECTOR_X) * speed,
                Math.max(-0.08D, Math.min(0.12D, victim.getDeltaMovement().y)),
                data.getDouble(VECTOR_Z) * speed);
        if (!AltarEncounter.fits(boss, level, victim.getBoundingBox().expandTowards(impulse))) {
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            clear(data);
            return;
        }
        victim.setDeltaMovement(impulse);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
    }

    private static void clear(CompoundTag data) {
        data.remove(OWNER);
        data.remove(EXPIRES);
        data.remove(FROM_X);
        data.remove(FROM_Z);
        data.remove(VECTOR_X);
        data.remove(VECTOR_Z);
        data.remove(DISTANCE);
    }
}
