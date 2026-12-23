package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.ThroatGrabOptions;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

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
    private static final String PHASE = "ShenronThrowPhase";
    private static final String COASTING = "ShenronThrowCoasting";
    private static final String VERTICAL = "ShenronThrowVertical";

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
        data.putInt(PHASE, boss.getCombatPhase());
        data.putDouble(VERTICAL, impulse.y);
        data.remove(COASTING);
        victim.setDeltaMovement(impulse);
        victim.setOnGround(false);
        victim.horizontalCollision = false;
        victim.verticalCollision = false;
        victim.verticalCollisionBelow = false;
        victim.hasImpulse = true;
        victim.hurtMarked = true;
        victim.fallDistance = 0.0F;
        Vec3 grip = victim.position().add(0, ThroatGrabPose.throatHeight(victim), 0);
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.GRAB_THROW, victim.getId(),
                grip, grip.add(impulse), victim.getBbWidth());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof ShenronBossEntity) event.getEntity().stopRiding();
        clear(event.getEntity().getPersistentData());
    }

    @SubscribeEvent
    public static void afterEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity victim)
                || !(victim.level() instanceof ServerLevel level)) return;
        CompoundTag data = victim.getPersistentData();
        if (!data.hasUUID(OWNER)) return;

        Entity owner = level.getEntity(data.getUUID(OWNER));
        if (!(owner instanceof ShenronBossEntity boss) || !boss.isAlive()
                || !boss.hasAdvancedCombatSkills() || boss.isCombatSuppressed() || boss.getCombatPhase() != data.getInt(PHASE)
                || !boss.isValidCombatTarget(victim)
                || LindverCombatRules.timerExpired(
                com.bich.shenron.temporal.TemporalEntityTime.time(victim), data.getLong(EXPIRES))) {
            clear(data);
            return;
        }

        double dx = victim.getX() - data.getDouble(FROM_X);
        double dz = victim.getZ() - data.getDouble(FROM_Z);
        double travelled = Math.max(0, dx * data.getDouble(VECTOR_X) + dz * data.getDouble(VECTOR_Z));
        double maximumDistance = data.getDouble(DISTANCE);
        boolean ground = victim.onGround() && level.getBlockCollisions(victim,
                victim.getBoundingBox().move(0, -.06, 0)).iterator().hasNext();

        // Walls, ceilings, floors and other solid entities are obstructions.
        boolean hitOtherEntity = !level.getEntities(victim,
                victim.getBoundingBox().inflate(0.10D), other ->
                        other instanceof LivingEntity living && other != boss && other.isPushable()
                                && boss.isValidCombatTarget(living)).isEmpty();
        if (ground || !data.getBoolean(COASTING) && (victim.horizontalCollision
                || victim.verticalCollision && !victim.verticalCollisionBelow || hitOtherEntity)) {
            clear(data);
            ShenronCombatDamage.hitPhase3ThrowCollision(boss, victim);
            // Visual impact comes only from real obstacle collision, never
            // simply from the 18-24 block throw-distance limit.
            Vec3 contact = victim.position().add(0.0D,
                    ground ? .035 : victim.getBbHeight() * 0.35D, 0.0D);
            ArenaResonance.impact(boss, ArenaResonanceProfile.THROAT_GRAB, contact);
            SkillMomentPacket.instant(level, SkillMomentPacket.Kind.GRAB_CRUSH, victim.getId(),
                    ground ? contact.add(0, 1, 0) : contact.subtract(victim.getKnownMovement()), contact, .8F);
            level.playSound(null, contact.x, contact.y, contact.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.9F, 1.35F);
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            return;
        }

        if (data.getBoolean(COASTING)) return;
        if (travelled >= maximumDistance - 0.05D) {
            victim.setDeltaMovement(victim.getDeltaMovement().multiply(0, 1, 0));
            victim.hasImpulse = true;
            victim.hurtMarked = true;
            data.putBoolean(COASTING, true);
            return;
        }

        double speed = Math.min(1.35D, maximumDistance - travelled);
        double vertical = victim instanceof ServerPlayer
                ? (data.getDouble(VERTICAL) - .08) * .98 : victim.getDeltaMovement().y;
        data.putDouble(VERTICAL, vertical);
        Vec3 impulse = new Vec3(data.getDouble(VECTOR_X) * speed,
                vertical, data.getDouble(VECTOR_Z) * speed);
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
        data.remove(PHASE);
        data.remove(COASTING);
        data.remove(VERTICAL);
    }
}
