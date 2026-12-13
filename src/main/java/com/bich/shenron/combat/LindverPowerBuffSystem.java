package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.temporal.TemporalEntityTime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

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
    public static final int AURA_BURST_TICK = 8, AURA_FADE_TICKS = 16;

    private static final String POSE_END_TAG = "ShenronVoidLindverPowerPoseUntil";
    private static final String BUFF_END_TAG = "ShenronVoidLindverPowerBuffUntil";
    private static final String BUFF_START_TAG = "ShenronVoidLindverPowerBuffStart";

    private LindverPowerBuffSystem() {}

    public static boolean isActive(LindverEntity lindver) {
        if (lindver == null || !lindver.isAlive() || lindver.isRemoved()) return false;
        CompoundTag data = lindver.getPersistentData();
        long until = data.getLong(BUFF_END_TAG);
        long now = TemporalEntityTime.time(lindver);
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
        long now = TemporalEntityTime.time(lindver);
        CompoundTag data = lindver.getPersistentData();
        data.putLong(BUFF_START_TAG, now);
        data.putLong(BUFF_END_TAG, now + BUFF_DURATION_TICKS);
        data.putLong(POSE_END_TAG, now + 12L);
        lindver.setPowerAura(now, now + BUFF_DURATION_TICKS, null);
        // Upper-body-only pose: the instant buff does not cancel ground locomotion.
        lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_POWER);
        LindverRageSystem.onSkillCast(lindver); // Every skill cast earns +2 Rage.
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
        CompoundTag data = boss.getPersistentData();
        if (data.contains(BUFF_END_TAG) && !boss.level().isClientSide()) {
            long start = data.getLong(BUFF_START_TAG);
            long end = Math.min(data.getLong(BUFF_END_TAG), TemporalEntityTime.time(boss));
            boss.setPowerAura(start, end, null);
        }
        data.remove(BUFF_START_TAG);
        data.remove(BUFF_END_TAG);
        data.remove(POSE_END_TAG);
        if (boss.getEarlySkillPose() == LindverEarlySkillRules.POSE_POWER)
            boss.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
    }

    @SubscribeEvent
    public static void resumeVisual(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LindverEntity boss && isActive(boss)) {
            CompoundTag data = boss.getPersistentData();
            boss.setPowerAura(data.getLong(BUFF_START_TAG), data.getLong(BUFF_END_TAG), null);
        }
    }

    @SubscribeEvent
    public static void onLindverTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel)) return;
        CompoundTag data = lindver.getPersistentData();
        if (lindver.getEarlySkillPose() == LindverEarlySkillRules.POSE_POWER
                && (TemporalEntityTime.time(lindver) >= data.getLong(POSE_END_TAG)
                    || !lindver.isAlive() || ShenronStunHandler.isStunned(lindver))) {
            lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
            data.remove(POSE_END_TAG);
        }
        if (!isActive(lindver)) {
            clear(lindver);
            var aura = lindver.powerAura();
            if (aura != null && TemporalEntityTime.time(lindver) >= aura.end() + AURA_FADE_TICKS)
                lindver.clearPowerAura();
            return;
        }
        long start = data.getLong(BUFF_START_TAG), age = TemporalEntityTime.time(lindver) - start;
        if (age >= AURA_BURST_TICK && age <= AURA_BURST_TICK + 2) {
            var aura = lindver.powerAura();
            if (aura != null && aura.wave() == null)
                lindver.setPowerAura(start, data.getLong(BUFF_END_TAG), lindver.position());
        }
    }
}
