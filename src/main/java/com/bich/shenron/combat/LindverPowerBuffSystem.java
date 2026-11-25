package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

/**
 * Lindver Skill 1: 300 AI selection points, +300% ALL outgoing damage for 10s.
 * The points are a selection WEIGHT, not Rage or a resource cost.
 * The resulting damage multiplier is 4.0x (base + 300% of base).
 *
 * The server level game-time expiry is persistent across save/reload.
 * This system does not alter attack attributes or apply MobEffects, so it
 * cannot be accidentally stacked with itself or stripped by potion cleanses.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverPowerBuffSystem {
    public static final int SKILL_ONE_WEIGHT = 300;
    public static final int BUFF_DURATION_TICKS = 200;
    public static final double TOTAL_DAMAGE_MULTIPLIER = 4.0D;

    private static final String POSE_END_TAG = "ShenronVoidLindverPowerPoseUntil";
    private static final String BUFF_END_TAG = "ShenronVoidLindverPowerBuffUntil";
    private static final String BUFF_START_TAG = "ShenronVoidLindverPowerBuffStart";
    private static final DustParticleOptions PURPLE_POWER =
            new DustParticleOptions(new Vector3f(0.75F, 0.18F, 1.0F), 1.6F);
    private static final DustParticleOptions GOLD_POWER =
            new DustParticleOptions(new Vector3f(1.0F, 0.68F, 0.16F), 1.3F);

    private LindverPowerBuffSystem() {}

    public static boolean isActive(LindverEntity lindver) {
        if (lindver == null || !lindver.isAlive() || lindver.isRemoved()) return false;
        CompoundTag data = lindver.getPersistentData();
        long until = data.getLong(BUFF_END_TAG);
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(lindver);
        return until > now && data.getLong(BUFF_START_TAG) <= now;
    }

    /** Ready weight for Lindver's special-skill selector (not the Rage bar). */
    public static int selectionWeight(ServerLevel level, LindverEntity lindver,
                                      LivingEntity target) {
        return LindverCombatController.canBeginEarlySkill(level, lindver, 1)
                && LindverTacticalAI.isEnemy(level, lindver, target) && !isActive(lindver)
                ? SKILL_ONE_WEIGHT : 0;
    }

    /** Only special skill currently defined: cast once when it is eligible. */
    public static boolean tryCast(ServerLevel level, LindverEntity lindver,
                                  LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(lindver) && selectionWeight(level, lindver, target) <= 0) return false;
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(lindver);
        CompoundTag data = lindver.getPersistentData();
        data.putLong(BUFF_START_TAG, now);
        data.putLong(BUFF_END_TAG, now + BUFF_DURATION_TICKS);
        data.putLong(POSE_END_TAG, now + 12L);
        // Upper-body-only pose: the instant buff does not cancel ground locomotion.
        lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_POWER);
        ArenaResonance.instant(lindver, ArenaResonanceProfile.LINDVER_POWER_BUFF, lindver.position());
        LindverRageSystem.onSkillCast(lindver); // Every skill cast earns +2 Rage.

        double y = lindver.getY() + lindver.getBbHeight() * 0.55D;
        level.sendParticles(PURPLE_POWER, lindver.getX(), y, lindver.getZ(),
                42, 0.7D, 0.8D, 0.7D, 0.035D);
        level.sendParticles(GOLD_POWER, lindver.getX(), y, lindver.getZ(),
                24, 0.6D, 0.85D, 0.6D, 0.035D);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                lindver.getX(), y, lindver.getZ(), 18,
                0.55D, 0.8D, 0.55D, 0.06D);
        level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5F, 0.72F);
        return true;
    }

    /**
     * Applies to physical, magic, Void and modded damage attributed to Lindver.
     * This also includes the 7-stack Death Mark's Lindver-attributed Void burst.
     * We multiply the final attack amount once at the incoming-damage stage.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onOutgoingDamage(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || !(event.getSource().getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level) || !isActive(lindver))
            return;
        LivingEntity victim = event.getEntity();
        if (!LindverTacticalAI.isEnemy(level, lindver, victim)) return;

        float amount = event.getAmount();
        if (!Float.isFinite(amount) || amount <= 0.0F) return;
        event.setAmount((float) Math.min(Float.MAX_VALUE,
                (double) amount * TOTAL_DAMAGE_MULTIPLIER));
    }

    public static void clear(LindverEntity boss) {
        boss.getPersistentData().remove(BUFF_START_TAG);
        boss.getPersistentData().remove(BUFF_END_TAG);
        boss.getPersistentData().remove(POSE_END_TAG);
        if (boss.getEarlySkillPose() == LindverEarlySkillRules.POSE_POWER)
            boss.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
    }

    /** Quiet, clearly visible violet-gold charge; no HUD or Rage bar added. */
    @SubscribeEvent
    public static void onLindverTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level)) return;
        CompoundTag data = lindver.getPersistentData();
        if (lindver.getEarlySkillPose() == LindverEarlySkillRules.POSE_POWER
                && (com.bich.shenron.temporal.TemporalEntityTime.time(lindver) >= data.getLong(POSE_END_TAG)
                    || !lindver.isAlive() || ShenronStunHandler.isStunned(lindver))) {
            lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
            data.remove(POSE_END_TAG);
        }
        if (!isActive(lindver)) {
            clear(lindver);
            return;
        }
        if (lindver.tickCount % 5 != 0) return;
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(lindver) - lindver.getPersistentData().getLong(BUFF_START_TAG);
        double baseY = lindver.getY() + lindver.getBbHeight() * 0.2D;
        double radius = Math.max(0.65D, lindver.getBbWidth() * 0.85D);
        for (int i = 0; i < 6; i++) {
            double theta = age * 0.19D + i * Math.PI / 3.0D;
            double x = lindver.getX() + Math.cos(theta) * radius;
            double y = baseY + (age * 0.08D + i * 0.22D)
                    % Math.max(0.5D, lindver.getBbHeight() * 0.75D);
            double z = lindver.getZ() + Math.sin(theta) * radius;
            level.sendParticles(i % 2 == 0 ? PURPLE_POWER : GOLD_POWER,
                    x, y, z, 1, 0.05D, 0.05D, 0.05D, 0.0D);
        }
    }
}
