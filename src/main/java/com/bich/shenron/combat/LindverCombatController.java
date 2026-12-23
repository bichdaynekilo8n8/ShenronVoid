package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.hud.LindverHudPackets;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import com.mojang.brigadier.Command;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Native Lindver-only combat foundation, with no vanilla boss AI.
 *
 * All Lindvers own their HP, shield and combat state.
 * Command and Phase-4 summons own independent HP, shield and combat state.
 * Phase-4 vitality is defined by LindverEntity, never copied back from its owner.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverCombatController {
    public static final String SOLO_TAG = "ShenronVoidLindverStandalone";
    private static final String LAST_ATTACKER_TAG = "ShenronVoidLindverLastAttacker";
    private static final String LAST_ATTACKER_AT_TAG = "ShenronVoidLindverLastAttackerAt";
    private static final String LAST_DAMAGE_TICK_TAG = "ShenronVoidLindverLastDamageTick";
    private static final String TARGET_CHARGE_TAG = "ShenronVoidLindverTargetCharge";
    private static final String SPEAR_CHARGE_TAG = "ShenronVoidLindverSpearCharge";
    private static final String ATTACK_MODE_TAG = "ShenronVoidLindverAttackMode";
    private static final String ATTACK_TIME_TAG = "ShenronVoidLindverAttackTime";
    private static final String ATTACK_VICTIM_TAG = "ShenronVoidLindverAttackVictim";
    private static final String ATTACK_FACING_TAG = "ShenronVoidLindverAttackFacing";
    private static final String ATTACK_HIT_RAGE_TAG = "ShenronVoidLindverAttackHitRage";
    private static final String ATTACK_SEQUENCE_TAG = "ShenronVoidLindverAttackSequence";
    private static final String ATTACK_RECORDED_TAG = "ShenronVoidLindverAttackRecorded";
    private static final String ATTACK_CHOICE_COUNTER_TAG = "ShenronVoidLindverAttackChoiceCounter";
    private static final String LAST_ATTACK_MODE_TAG = "ShenronVoidLindverLastAttackMode";
    private static final String PREVIOUS_ATTACK_MODE_TAG = "ShenronVoidLindverPreviousAttackMode";
    private static final String RECOVERY_TARGET_TAG = "ShenronVoidLindverRecoveryTarget";
    public static final String OWNER_MISSING_TICKS_TAG = "ShenronVoidLindverOwnerMissingTicks";
    private static final String MODE_COOLDOWN_PREFIX = "ShenronVoidLindverModeCooldown";

    private static final String LATE_CAST_START = "ShenronVoidLindverLateCastStart";
    private static final String LATE_CAST_DEADLINE = "ShenronVoidLindverLateCastDeadline";
    private static final String MID_CAST_DEADLINE = "ShenronVoidLindverMidCastDeadline";
    private static final String EARLY_CAST_DEADLINE = "ShenronVoidLindverEarlyCastDeadline";
    private static final String AIR_AIM_X = "ShenronVoidLindverAirAimX";
    private static final String AIR_AIM_Y = "ShenronVoidLindverAirAimY";
    private static final String AIR_AIM_Z = "ShenronVoidLindverAirAimZ";
    private static final String DRAGON_AIM_X = "ShenronVoidLindverDragonAimX";
    private static final String DRAGON_AIM_Y = "ShenronVoidLindverDragonAimY";
    private static final String DRAGON_AIM_Z = "ShenronVoidLindverDragonAimZ";
    private static final double DRAGON_ANIMATION_START = LindverDragonVolleySystem.RELEASE_ANIMATION_START;
    private static final double DRAGON_CAST_FINISH = 61.0D;
    private static final int BASIC_ATTACK_WEIGHT = 1100;
    private static final int AIR_SLASH_WEIGHT = 1250;
    private static final int DRAGON_VOLLEY_WEIGHT = 460;
    private static final int SHADOW_CHAIN_WEIGHT = 280;
    private static final int SWORD_STORM_WEIGHT = 620;
    private static final int FALLING_SWORD_WEIGHT = 420;
    private static final int DIVE_SLAM_WEIGHT = 780;
    private static final int CLAW_FRENZY_WEIGHT = 720;
    private static final int SHADOW_TRAP_WEIGHT = 650;
    private static final int HOMING_BARRAGE_WEIGHT = 420;
    private static final int IMPALE_WEIGHT = 380;
    private static final int AERIAL_ASSAULT_WEIGHT = 150;
    private static final int ENDER_DRAGON_SHADOW_WEIGHT = 300;
    private static final int POWER_BUFF_WEIGHT = 260;
    private static final double GROUP_RECOVERY_TICKS = 20.0D;
    private static final double TARGET_PERIOD_TICKS = 10.0D;
    private static final double NORMAL_HIT_TICK = 7.0D;
    private static final double NORMAL_FINISH_TICK = 11.0D;
    private static final double COMBO_FINISH_TICK = 56.0D;
    private static final double[] COMBO_HIT_TICKS = {7, 18, 29, 40, 51};
    private static final double[] COMBO_BASE_DAMAGE = {20, 10, 24, 18, 50};
    private static final double[] COMBO_MAX_HP_RATIO = {0.02, 0.01, 0.04, 0.03, 0.08};
    private static final int ATTACK_NORMAL = 1;
    private static final int ATTACK_COMBO = 2;
    private static final int ATTACK_AIR_SLASH = 3;
    private static final int ATTACK_DRAGON_VOLLEY = 4;
    private static final int ATTACK_SHADOW_CHAIN = 5;
    private static final int ATTACK_SWORD_STORM = 6;
    private static final int ATTACK_FALLING_SWORD = 7;
    private static final int ATTACK_DIVE_SLAM = 8;
    private static final int ATTACK_CLAW_FRENZY = 9;
    private static final int ATTACK_SHADOW_TRAP = 10;
    private static final int ATTACK_HOMING_BARRAGE = 11;
    private static final int ATTACK_IMPALE = 12;
    private static final int ATTACK_AERIAL_ASSAULT = 13;
    private static final int ATTACK_ULTIMATE_LASER = 14;
    private static final int ATTACK_POWER_BUFF = 15;
    // Kept at 16 so existing worlds do not reinterpret saved attack modes.
    private static final int ATTACK_ENDER_DRAGON_SHADOW = 16;
    private static final int DAMAGE_INTERVAL_TICKS = 40;
    private static final float MAX_DAMAGE_PER_HIT = 100.0F;
    private static final float SOLO_HEALTH = 1000.0F;
    private static final double SPEAR_REACH = 5.0D;
    private static final double HALF_AURA = 32.0D;
    private static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS = new ThreadLocal<>();
    private static final Map<UUID, ServerBossEvent> SOLO_BARS = new HashMap<>();
    private static final Map<UUID, ServerBossEvent> SOLO_SHIELD_BARS = new HashMap<>();
    private record HudSent(long at,float armor,float maximum,int laser,float hp) { }
    private static final Map<UUID,HudSent> SOLO_HUD_SENT = new HashMap<>();

    private LindverCombatController() {}

    public static boolean isStandalone(LindverEntity lindver) {
        return lindver != null;
    }

    public static boolean isLindver(LindverEntity lindver) {
        return lindver != null;
    }

    /** Command/debug view of the currently committed Lindver action. */
    public static int getCurrentSkillId(LindverEntity lindver) {
        if (lindver == null) return 0;
        return switch (lindver.getPersistentData().getInt(ATTACK_MODE_TAG)) {
            case ATTACK_POWER_BUFF -> 1;
            case ATTACK_AIR_SLASH -> 2;
            case ATTACK_DRAGON_VOLLEY -> 3;
            case ATTACK_SHADOW_CHAIN -> 4;
            case ATTACK_SWORD_STORM -> 5;
            case ATTACK_FALLING_SWORD -> 6;
            case ATTACK_DIVE_SLAM -> 7;
            case ATTACK_CLAW_FRENZY -> 8;
            case ATTACK_SHADOW_TRAP -> 9;
            case ATTACK_HOMING_BARRAGE -> 10;
            case ATTACK_IMPALE -> 11;
            case ATTACK_AERIAL_ASSAULT -> 12;
            case ATTACK_ENDER_DRAGON_SHADOW -> 13;
            case ATTACK_ULTIMATE_LASER -> 14;
            case ATTACK_NORMAL, ATTACK_COMBO -> -1;
            default -> 0;
        };
    }

    public static String getCurrentSkillName(LindverEntity lindver) {
        int id = getCurrentSkillId(lindver);
        if (id == -1) return "MELEE";
        if (id == 14) return "ULTIMATE_LASER";
        return id == 0 ? "IDLE" : skillName(id);
    }

    public static long getAttackChoiceCounter(LindverEntity lindver) {
        return lindver == null ? 0L
                : lindver.getPersistentData().getLong(ATTACK_CHOICE_COUNTER_TAG);
    }

    public static int getLastAttackChoiceId(LindverEntity lindver) {
        if (lindver == null) return 0;
        int mode = lindver.getPersistentData().getInt(LAST_ATTACK_MODE_TAG);
        return switch (mode) {
            case ATTACK_POWER_BUFF -> 1;
            case ATTACK_AIR_SLASH -> 2;
            case ATTACK_DRAGON_VOLLEY -> 3;
            case ATTACK_SHADOW_CHAIN -> 4;
            case ATTACK_SWORD_STORM -> 5;
            case ATTACK_FALLING_SWORD -> 6;
            case ATTACK_DIVE_SLAM -> 7;
            case ATTACK_CLAW_FRENZY -> 8;
            case ATTACK_SHADOW_TRAP -> 9;
            case ATTACK_HOMING_BARRAGE -> 10;
            case ATTACK_IMPALE -> 11;
            case ATTACK_AERIAL_ASSAULT -> 12;
            case ATTACK_ENDER_DRAGON_SHADOW -> 13;
            case ATTACK_ULTIMATE_LASER -> 14;
            case ATTACK_NORMAL, ATTACK_COMBO -> -1;
            default -> 0;
        };
    }

    public static String skillName(int skill) {
        return switch (skill) {
            case 1 -> "POWER_BUFF";
            case 2 -> "AIR_SLASH";
            case 3 -> "DRAGON_VOLLEY";
            case 4 -> "SHADOW_CHAIN";
            case 5 -> "SWORD_STORM";
            case 6 -> "FALLING_SWORD";
            case 7 -> "DIVE_SLAM";
            case 8 -> "CLAW_FRENZY";
            case 9 -> "SHADOW_TRAP";
            case 10 -> "HOMING_BARRAGE";
            case 11 -> "IMPALE";
            case 12 -> "AERIAL_ASSAULT";
            case 13 -> "ENDER_DRAGON_SHADOW";
            case 14 -> "ULTIMATE_LASER";
            default -> "UNKNOWN";
        };
    }

    /** Starts the real numbered skill; only an OP test lease may bypass eligibility. */
    public static boolean forceSkillForCommand(ServerLevel level, LindverEntity lindver,
                                               LivingEntity target, int skill) {
        if (!com.bich.shenron.command.ForceSkillTest.active(lindver)
                && (level == null || lindver == null || !lindver.isAlive()
                || !ShenronPhase5LindverShadow.mayBeginSelectedSkill(lindver, skill)
                || (lindver.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(lindver)) || ShenronStunHandler.isStunned(lindver)
                || lindver.getPersistentData().getInt(ATTACK_MODE_TAG) != 0
                || !LindverTacticalAI.isEnemy(level, lindver, target))) return false;
        CompoundTag data = lindver.getPersistentData();
        if (skill >= 1 && skill <= 4 && !canBeginEarlySkill(level, lindver, skill)) return false;
        if (skill >= 5 && skill <= 8 && !canBeginMidSkill(level, lindver, skill)) return false;
        if (skill >= 9 && skill <= 12 && !canBeginLateSkill(level, lindver, skill)) return false;
        if (!com.bich.shenron.command.ForceSkillTest.active(lindver) && skill == 13 && (!isModeReady(data, ATTACK_ENDER_DRAGON_SHADOW,
                com.bich.shenron.temporal.TemporalEntityTime.time(lindver))
                || (!com.bich.shenron.command.ForceSkillTest.active(lindver) && LindverEnderDragonShadowSystem.selectionWeight(level, lindver, target) <= 0))) return false;
        if (skill == 14) return forceUltimateForCommand(level, lindver, target);
        if (skill == 1) {
            if (!LindverPowerBuffSystem.tryCast(level, lindver, target)) return false;
            rememberAttackChoice(data, ATTACK_POWER_BUFF);
            setModeCooldown(data, ATTACK_POWER_BUFF, com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
            data.putDouble(RECOVERY_TARGET_TAG, GROUP_RECOVERY_TICKS);
            data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
            return true;
        }
        int expectedMode = switch (skill) {
            case 2 -> ATTACK_AIR_SLASH;
            case 3 -> ATTACK_DRAGON_VOLLEY;
            case 4 -> ATTACK_SHADOW_CHAIN;
            case 5 -> ATTACK_SWORD_STORM;
            case 6 -> ATTACK_FALLING_SWORD;
            case 7 -> ATTACK_DIVE_SLAM;
            case 8 -> ATTACK_CLAW_FRENZY;
            case 9 -> ATTACK_SHADOW_TRAP;
            case 10 -> ATTACK_HOMING_BARRAGE;
            case 11 -> ATTACK_IMPALE;
            case 12 -> ATTACK_AERIAL_ASSAULT;
            case 13 -> ATTACK_ENDER_DRAGON_SHADOW;
            default -> 0;
        };
        if (expectedMode == 0) return false;
        switch (skill) {
            case 2 -> startAirSlash(lindver, target, data);
            case 3 -> startDragonVolley(level, lindver, target, data);
            case 4 -> startShadowChain(level, lindver, target, data);
            case 5 -> startSwordStorm(level, lindver, target, data);
            case 6 -> startFallingSword(level, lindver, target, data);
            case 7 -> startDiveSlam(level, lindver, target, data);
            case 8 -> startClawFrenzy(level, lindver, target, data);
            case 9 -> startShadowTrap(level, lindver, target, data);
            case 10 -> startHomingBarrage(level, lindver, target, data);
            case 11 -> startImpale(level, lindver, target, data);
            case 12 -> startAerialAssault(level, lindver, target, data);
            case 13 -> startEnderDragonShadow(level, lindver, target, data);
            default -> { return false; }
        }
        return data.getInt(ATTACK_MODE_TAG) == expectedMode;
    }

    public static boolean forceUltimateForCommand(ServerLevel level, LindverEntity lindver,
                                                  LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(lindver) && (level == null || lindver == null || !lindver.isAlive()
                || lindver.isPhaseFiveShadow()
                || lindver.getPersistentData().getInt(ATTACK_MODE_TAG) != 0
                || !LindverUltimateLaserSystem.canStart(level, lindver, target))) return false;
        if (!LindverUltimateLaserSystem.start(level, lindver, target)) return false;
        CompoundTag data = lindver.getPersistentData();
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_ULTIMATE_LASER);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        return true;
    }

    /** Internal skill-21 entry. Native/operator Ultimate remains Rage-gated. */
    static boolean startShadowUltimate(ServerLevel level, LindverEntity shade, LivingEntity target) {
        if (!LindverUltimateLaserSystem.startShadow(level, shade, target)) return false;
        CompoundTag data = shade.getPersistentData();
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_ULTIMATE_LASER);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        return true;
    }

    public static void cancelCommandTest(LindverEntity boss) {
        if (hasActiveAttack(boss)) finishAttack(boss, boss.getPersistentData());
        LindverUltimateLaserSystem.finish(boss);
    }

    public static void resetCooldownsForCommand(LindverEntity lindver) {
        if (lindver == null || lindver.level().isClientSide) return;
        CompoundTag data = lindver.getPersistentData();
        for (int mode = 1; mode <= ATTACK_ENDER_DRAGON_SHADOW; mode++)
            data.remove(MODE_COOLDOWN_PREFIX + mode);
        LindverUltimateLaserSystem.resetCooldownForCommand(lindver);
        data.putDouble(RECOVERY_TARGET_TAG, GROUP_RECOVERY_TICKS);
        data.putDouble(SPEAR_CHARGE_TAG, GROUP_RECOVERY_TICKS);
    }

    public static void despawnForCommand(LindverEntity lindver) {
        if (lindver == null || lindver.level().isClientSide || lindver.isRemoved()) return;
        CompoundTag data = lindver.getPersistentData();
        if (data.getInt(ATTACK_MODE_TAG) != 0) finishAttack(lindver, data);
        LindverAerialAssaultSystem.finish(lindver);
        LindverUltimateLaserSystem.finish(lindver);
        lindver.discard();
    }

    public static boolean setCommandTarget(ServerLevel level, LindverEntity lindver,
                                           LivingEntity target) {
        if (!LindverTacticalAI.isEnemy(level, lindver, target)) return false;
        lindver.getPersistentData().putUUID(LAST_ATTACKER_TAG, target.getUUID());
        lindver.getPersistentData().putLong(LAST_ATTACKER_AT_TAG,
                com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        lindver.setTarget(target);
        return true;
    }

    public static String baseWeightSummary() {
        int total = BASIC_ATTACK_WEIGHT + POWER_BUFF_WEIGHT + AIR_SLASH_WEIGHT
                + DRAGON_VOLLEY_WEIGHT + SHADOW_CHAIN_WEIGHT + SWORD_STORM_WEIGHT
                + FALLING_SWORD_WEIGHT + DIVE_SLAM_WEIGHT + CLAW_FRENZY_WEIGHT
                + SHADOW_TRAP_WEIGHT + HOMING_BARRAGE_WEIGHT + IMPALE_WEIGHT
                + AERIAL_ASSAULT_WEIGHT + ENDER_DRAGON_SHADOW_WEIGHT;
        return "MELEE=" + BASIC_ATTACK_WEIGHT + ", 1=" + POWER_BUFF_WEIGHT
                + ", 2=" + AIR_SLASH_WEIGHT + ", 3=" + DRAGON_VOLLEY_WEIGHT
                + ", 4=" + SHADOW_CHAIN_WEIGHT + ", 5=" + SWORD_STORM_WEIGHT
                + ", 6=" + FALLING_SWORD_WEIGHT + ", 7=" + DIVE_SLAM_WEIGHT
                + ", 8=" + CLAW_FRENZY_WEIGHT + ", 9=" + SHADOW_TRAP_WEIGHT
                + ", 10=" + HOMING_BARRAGE_WEIGHT + ", 11=" + IMPALE_WEIGHT
                + ", 12=" + AERIAL_ASSAULT_WEIGHT + ", 13="
                + ENDER_DRAGON_SHADOW_WEIGHT + " (base total=" + total + ")";
    }

    public static boolean canBeginEarlySkill(ServerLevel level, LindverEntity boss, int skill) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        if (boss == null || boss.isPhaseFiveUltimateShadow() || boss.level() != level || !boss.isAlive() || boss.isRemoved()
                || (boss.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || (boss.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || ShenronStunHandler.isStunned(boss)
                || hasActiveAttack(boss)) return false;
        int mode = switch (skill) {
            case 1 -> ATTACK_POWER_BUFF;
            case 2 -> ATTACK_AIR_SLASH;
            case 3 -> ATTACK_DRAGON_VOLLEY;
            case 4 -> ATTACK_SHADOW_CHAIN;
            default -> 0;
        };
        return mode != 0 && isModeReady(boss.getPersistentData(), mode, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
    }

    public static double shadowChainElapsed(LindverEntity boss) {
        return boss.getPersistentData().getInt(ATTACK_MODE_TAG) == ATTACK_SHADOW_CHAIN
                ? boss.getPersistentData().getDouble(ATTACK_TIME_TAG) : -1.0D;
    }

    /** Abort the windup/chain; already released straight projectiles keep their own flight. */
    private static void abortEarlyCast(LindverEntity boss) {
        int mode = boss.getPersistentData().getInt(ATTACK_MODE_TAG);
        if (mode == ATTACK_AIR_SLASH || mode == ATTACK_DRAGON_VOLLEY || mode == ATTACK_SHADOW_CHAIN) {
            boss.getPersistentData().putDouble(ATTACK_TIME_TAG, 0.0D);
            finishAttack(boss, boss.getPersistentData());
        }
    }

    /** Cancel only Skill 1-4 transient work; never touch an unrelated active skill. */
    public static void cancelEarlySkills(ServerLevel level, LindverEntity boss) {
        abortEarlyCast(boss);
        LindverAirSlashSystem.clear(boss);
        LindverDragonVolleySystem.clear(boss);
        LindverShadowChainSystem.cancel(level, boss);
        boss.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
    }

    /** Independent deadline prevents corrupt/reloaded cast clocks from freezing the boss. */
    public static void validateEarlyCast(ServerLevel level, LindverEntity boss) {
        CompoundTag data = boss.getPersistentData();
        int mode = data.getInt(ATTACK_MODE_TAG);
        if (LindverShadowChainSystem.isActive(boss) && mode != ATTACK_SHADOW_CHAIN)
            LindverShadowChainSystem.cancel(level, boss);
        if (mode != ATTACK_AIR_SLASH && mode != ATTACK_DRAGON_VOLLEY && mode != ATTACK_SHADOW_CHAIN) return;
        double time = data.getDouble(ATTACK_TIME_TAG);
        Entity found = data.hasUUID(ATTACK_VICTIM_TAG) ? level.getEntity(data.getUUID(ATTACK_VICTIM_TAG)) : null;
        if (!Double.isFinite(time) || time < 0.0D || !data.contains(EARLY_CAST_DEADLINE)
                || com.bich.shenron.temporal.TemporalEntityTime.time(boss) > data.getLong(EARLY_CAST_DEADLINE)
                || !LindverTacticalAI.isEnemy(level, boss, found instanceof LivingEntity living ? living : null)
                || ShenronStunHandler.isStunned(boss)) {
            abortEarlyCast(boss);
        }
    }

    public static boolean canBeginMidSkill(ServerLevel level, LindverEntity boss, int skill) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        if (boss == null || boss.isPhaseFiveUltimateShadow() || boss.level() != level || !boss.isAlive() || boss.isRemoved()
                || (boss.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || (boss.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || ShenronStunHandler.isStunned(boss)
                || hasActiveAttack(boss)) return false;
        int mode = switch (skill) {
            case 5 -> ATTACK_SWORD_STORM; case 6 -> ATTACK_FALLING_SWORD;
            case 7 -> ATTACK_DIVE_SLAM; case 8 -> ATTACK_CLAW_FRENZY; default -> 0;
        };
        return mode != 0 && isModeReady(boss.getPersistentData(), mode, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
    }

    public static void validateMidCast(ServerLevel level, LindverEntity boss) {
        int skill = getCurrentSkillId(boss);
        if (skill < 5 || skill > 8) return;
        CompoundTag data = boss.getPersistentData();
        double time = data.getDouble(ATTACK_TIME_TAG);
        Entity found = data.hasUUID(ATTACK_VICTIM_TAG) ? level.getEntity(data.getUUID(ATTACK_VICTIM_TAG)) : null;
        if (!Double.isFinite(time) || time < 0 || !data.contains(MID_CAST_DEADLINE)
                || com.bich.shenron.temporal.TemporalEntityTime.time(boss) > data.getLong(MID_CAST_DEADLINE)
                || !LindverMidSkillSupport.validCaster(level, boss, found instanceof LivingEntity living ? living : null))
            finishAttack(boss, data);
    }

    public static void cancelMidSkills(ServerLevel level, LindverEntity boss) {
        // Remove owned projectiles BEFORE finishAttack drops their tracking state.
        LindverSwordStormSystem.cancel(level, boss);
        LindverFallingSwordSystem.cancel(level, boss);
        LindverDiveSlamSystem.finish(boss);
        LindverClawFrenzySystem.finish(boss);
        int skill = getCurrentSkillId(boss);
        if (skill >= 5 && skill <= 8) finishAttack(boss, boss.getPersistentData());
        boss.setMidSkillPose(LindverMidSkillRules.NONE);
    }

    public static boolean canBeginLateSkill(ServerLevel level, LindverEntity boss, int skill) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        if (boss == null || boss.isPhaseFiveUltimateShadow() || boss.level() != level || !boss.isAlive() || boss.isRemoved()
                || (boss.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || (boss.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || ShenronStunHandler.isStunned(boss)
                || hasActiveAttack(boss)) return false;
        int mode = switch (skill) {
            case 9 -> ATTACK_SHADOW_TRAP; case 10 -> ATTACK_HOMING_BARRAGE;
            case 11 -> ATTACK_IMPALE; case 12 -> ATTACK_AERIAL_ASSAULT; default -> 0;
        };
        return mode != 0 && isModeReady(boss.getPersistentData(), mode, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
    }

    public static void lockLateFacing(LindverEntity boss, Vec3 direction) {
        if (!LindverLateSkillRules.finite(direction.x, direction.y, direction.z)
                || direction.horizontalDistanceSqr() < 0.0001D) return;
        float yaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
        boss.getPersistentData().putFloat(ATTACK_FACING_TAG, yaw);
        boss.setYRot(yaw); boss.setYBodyRot(yaw); boss.setYHeadRot(yaw);
    }

    public static void validateLateCast(ServerLevel level, LindverEntity boss) {
        int skill = getCurrentSkillId(boss);
        if (skill < 9 || skill > 12) return;
        CompoundTag data = boss.getPersistentData();
        boolean active = switch (skill) {
            case 9 -> LindverShadowTrapSystem.isActive(boss);
            case 10 -> LindverHomingBarrageSystem.isActive(boss);
            case 11 -> LindverImpaleSystem.isActive(boss);
            default -> LindverAerialAssaultSystem.isActive(boss);
        };
        Entity found = data.hasUUID(ATTACK_VICTIM_TAG) ? level.getEntity(data.getUUID(ATTACK_VICTIM_TAG)) : null;
        boolean validTarget = LindverTacticalAI.isEnemy(level, boss, found instanceof LivingEntity living ? living : null);
        if (!active || !Double.isFinite(data.getDouble(ATTACK_TIME_TAG))
                || !data.contains(LATE_CAST_DEADLINE) || com.bich.shenron.temporal.TemporalEntityTime.time(boss) > data.getLong(LATE_CAST_DEADLINE)
                || com.bich.shenron.temporal.TemporalEntityTime.time(boss) < data.getLong(LATE_CAST_START)
                || ShenronStunHandler.isStunned(boss) || (skill != 12 && !validTarget)) finishAttack(boss, data);
    }

    public static void cancelLateSkills(ServerLevel level, LindverEntity boss) {
        LindverShadowTrapSystem.cancel(level, boss);
        LindverHomingBarrageSystem.cancel(level, boss);
        LindverImpaleSystem.finish(boss);
        LindverAerialAssaultSystem.finish(boss);
        int skill = getCurrentSkillId(boss);
        if (skill >= 9 && skill <= 12) finishAttack(boss, boss.getPersistentData());
        boss.setLateSkillPose(LindverLateSkillRules.NONE);
    }

    /** Keep world-time channels visually synchronized with their hit/release ticks. */
    public static double getAttackAnimationSpeed(LindverEntity lindver) {
        int mode = lindver.getPersistentData().getInt(ATTACK_MODE_TAG);
        return mode == ATTACK_DRAGON_VOLLEY || mode == ATTACK_FALLING_SWORD
                ? 1.0D : lindver.getAccelerationMultiplier();
    }

    /** Called from Shenron's Phase 4 spawn path, never for arbitrary Lindvers. */
    public static void configurePhaseFourBoss(LindverEntity lindver) {
        lindver.getPersistentData().putBoolean(SOLO_TAG, true);
        lindver.initializePhaseFourBoss();
        lindver.getPersistentData().remove("ShenronVoidPhase4ShieldPresent");
        configureAppearance(lindver);
        // Repair legacy saved NoAI/physics flags without changing the current skill.
        lindver.setNoAi(false);
        lindver.noPhysics = false;
        lindver.setInvulnerable(false);
        resetNativeAttribute(lindver, Attributes.ARMOR, 14.0D);
        resetNativeAttribute(lindver, Attributes.KNOCKBACK_RESISTANCE, 0.8D);
        resetNativeAttribute(lindver, Attributes.MOVEMENT_SPEED, 0.32D);
        resetNativeAttribute(lindver, Attributes.ATTACK_DAMAGE, 36.0D);
    }

    private static void resetNativeAttribute(LindverEntity body,
            net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> type,
            double value) {
        AttributeInstance attribute = body.getAttribute(type);
        if (attribute != null) attribute.setBaseValue(value);
    }

    public static void configureStandalone(LindverEntity lindver) {
        configureAppearance(lindver);
        lindver.setBossMaximumHealth(0.0F);
        lindver.getPersistentData().putBoolean(SOLO_TAG, true);
        AttributeInstance maxHealth = lindver.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(SOLO_HEALTH);
        lindver.setHealth(SOLO_HEALTH);
    }

    private static void configureAppearance(LindverEntity lindver) {
        lindver.setCustomName(Component.literal("Lindver"));
        lindver.setCustomNameVisible(true);
        lindver.setPersistenceRequired();
        AttributeInstance scale = lindver.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(1.2D);
        // Its dedicated GeckoLib mesh already includes the physical polearm.
    }

    /**
     * Incoming damage preserves each form's shield/HP intervals, cap and parry.
     * Combat alliances apply independently of AI target eligibility.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !isLindver(lindver) || lindver.level().isClientSide
                || event.isCanceled()) return;
        if ((lindver.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(lindver)) && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setCanceled(true);
            return;
        }
        // /kill must remain an administrative escape hatch during invulnerable skills.
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        if (lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                && ShenronPhase4Controller.findOwner(lindver) == null) {
            // No damage/false death receipt while the owner's chunk is loading.
            event.setCanceled(true);
            return;
        }
        if (LindverCombatRules.barrageBlocksDamage(false,
                LindverHomingBarrageSystem.isActive(lindver))) {
            event.setCanceled(true);
            return;
        }
        float incoming = event.getAmount();
        if (!Float.isFinite(incoming) || incoming <= 0.0F) {
            event.setCanceled(true);
            return;
        }
        if (isReflectedDamage(lindver, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        CompoundTag data = lindver.getPersistentData();
        Entity attacker = event.getSource().getEntity();
        if (!(lindver.level() instanceof ServerLevel level)) return;
        // Self damage, other Lindvers and the linked Shenron alliance must not
        // consume a parry roll, the 40-tick damage gate or the boss shield.
        if ((attacker instanceof LivingEntity living
                    && !LindverTacticalAI.canReceiveDamageFrom(level, lindver, living))
                || (attacker != null && lindver.isAlliedTo(attacker))
                || (event.getSource().getDirectEntity() != null
                    && lindver.isAlliedTo(event.getSource().getDirectEntity()))) {
            event.setCanceled(true);
            return;
        }
        if (attacker instanceof LivingEntity && attacker != lindver) {
            data.putUUID(LAST_ATTACKER_TAG, attacker.getUUID());
            data.putLong(LAST_ATTACKER_AT_TAG,
                    com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        }
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(lindver);
        if (LindverCombatRules.damageGateActive(data.contains(LAST_DAMAGE_TICK_TAG),
                now, data.getLong(LAST_DAMAGE_TICK_TAG), lindver.isPhaseFourBoss()
                        ? (lindver.getBossShield() > 0 ? ShenronShieldSystem.DAMAGE_INTERVAL_TICKS : 20)
                        : DAMAGE_INTERVAL_TICKS)) {
            event.setCanceled(true);
            return;
        }
        if (!lindver.isPhaseFiveUltimateShadow()
                && (attacker != null || event.getSource().getDirectEntity() != null)
                && lindver.getRandom().nextFloat() < 0.10F) {
            lindver.animateWingParry();
            if (lindver.isPhaseFiveShadow()) {
                Vec3 at = lindver.getBoundingBox().getCenter();
                Vec3 from = event.getSource().getSourcePosition();
                SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHIELD_CONTACT, lindver.getId(),
                        from == null ? at : from, at, .62F);
            }
            ArenaResonance.instant(lindver, ArenaResonanceProfile.LINDVER_WING_PARRY, lindver.position());
            if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.CRIT,
                    lindver.getX(), lindver.getY() + lindver.getBbHeight() * 0.65D,
                    lindver.getZ(), 18, 0.95D, 0.8D, 0.95D, 0.08D);
            level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.15F, 1.3F);
            event.setCanceled(true);
            return;
        }

        event.setAmount(lindver.isPhaseFourBoss() && lindver.getBossShield() > 0
                ? incoming : Math.min(incoming, MAX_DAMAGE_PER_HIT));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFinalIncoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof LindverEntity boss) || boss.level().isClientSide
                || event.isCanceled() || event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        float amount = event.getAmount();
        if (!Float.isFinite(amount) || amount <= 0.0F) { event.setCanceled(true); return; }
        if (boss.absorbBossShield(amount)) {
            recordSuccessfulIncomingDamage(boss);
            event.setCanceled(true);
        }
        else event.setAmount(Math.min(amount, MAX_DAMAGE_PER_HIT));
    }

    @SubscribeEvent
    public static void onHealthDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getNewDamage() > 0.0F)
            recordSuccessfulIncomingDamage(boss);
    }

    /** Detect synchronous reflection (including modded reflect damage) and thorns. */
    private static boolean isReflectedDamage(LindverEntity lindver, DamageSource source) {
        if (ShenronDamageRules.isSelfInflicted(source, lindver)
                || source.is(DamageTypes.THORNS)
                || lindver.getUUID().equals(ATTACKER_IN_PROGRESS.get())) return true;
        ResourceLocation key = source.typeHolder().unwrapKey()
                .map(value -> value.location()).orElse(null);
        if (key == null) return false;
        String path = key.getPath().toLowerCase(Locale.ROOT);
        return path.contains("reflect") || path.contains("thorns")
                || path.contains("rebound") || path.contains("retaliat");
    }

    /** Extra guarantee that later damage modifiers cannot exceed the cap. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStandaloneDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !isLindver(lindver) || event.getSource().is(DamageTypes.GENERIC_KILL))
            return;
        if ((lindver.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(lindver))) {
            event.setNewDamage(0.0F);
            return;
        }
        if (LindverHomingBarrageSystem.isActive(lindver)) {
            event.setNewDamage(0.0F);
            return;
        }
        float capped = Mth.clamp(event.getNewDamage(), 0.0F, MAX_DAMAGE_PER_HIT);
        event.setNewDamage(lindver.isPhaseFourBoss()
                ? (lindver.getBossShield() > 0 ? 0 : ShenronDamageRules.applyPassiveOneToHealth(
                        capped, lindver.getHealth(), lindver.getMaxHealth())) : capped);
    }

    /** The movement arbiter reads the same authoritative action state as combat. */
    public static boolean hasActiveAttack(LindverEntity lindver) {
        return lindver.getPersistentData().getInt(ATTACK_MODE_TAG) != 0;
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level) || !isLindver(lindver)) return;
        if (!lindver.isAlive()) {
            if (lindver.isPhaseFiveShadow())
                dissolveShadow(level, lindver);
            clearBossBars(lindver);
            return;
        }
        if (com.bich.shenron.command.ForceSkillTest.active(lindver)) {
            if (hasActiveAttack(lindver)) advanceAttack(level, lindver, lindver.getPersistentData(),
                    lindver.getPersistentData().getInt(ATTACK_MODE_TAG), 1.0D);
            return;
        }
        // /summon shenronvoid:lindver also creates a standalone boss,
        // even without the dedicated /shenronvoid lindver command.
        if (!lindver.getPersistentData().getBoolean(SOLO_TAG)) {
            if (lindver.isPhaseFiveShadow()) {
                dissolveShadow(level, lindver);
                return;
            }
            if (lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG))
                configurePhaseFourBoss(lindver);
            else configureStandalone(lindver);
        }
        // Shadow combat is strictly one-shot. Never show a separate boss bar,
        // auto-pick another attack, retarget players or run the 64-block aura.
        if (lindver.isPhaseFiveShadow()
                && !(lindver.isPhaseFiveUltimateShadow()
                    ? ShenronPhase5LindverUltimateShadow.tick(level, lindver)
                    : ShenronPhase5LindverShadow.tick(level, lindver))) return;
        if (lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)) {
            if (ShenronPhase4Controller.findOwner(lindver) == null) {
                if (hasActiveAttack(lindver)) suspendLinkedBody(level, lindver);
                lindver.getNavigation().stop();
                lindver.setTarget(null);
                lindver.setDeltaMovement(Vec3.ZERO);
                lindver.setInvulnerable(true);
                return;
            }
            // Restoring an owner never heals or resets accumulated Rage/cooldowns.
            lindver.setInvulnerable(false);
        }
        // HUD lifecycle also runs during summoning and stun. Combat gates do not freeze it.
        if (!lindver.isPhaseFiveShadow()) updateSoloBossBar(level, lindver);
        if(LindverTacticalAI.adaptive(lindver)&&lindver.isNoAi()){
            if(hasActiveAttack(lindver))finishAttack(lindver,lindver.getPersistentData());
            LindverTacticalAI.clear(lindver);return;
        }
        // Both creation paths use the same materialization and combat pipeline.
        if ((lindver.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(lindver))) {
            lindver.getNavigation().stop();
            lindver.setTarget(null);
            lindver.setDeltaMovement(Vec3.ZERO);
            return;
        }
        CompoundTag clock = lindver.getPersistentData();
        // All action clocks belong to this Lindver, including during owner loading.
        if (LindverCombatRules.shouldAbortAttackForStun(
                ShenronStunHandler.isStunned(lindver), clock.getInt(ATTACK_MODE_TAG))) {
            finishAttack(lindver, clock);
            lindver.getNavigation().stop();
            lindver.setDeltaMovement(Vec3.ZERO);
            return;
        }
        // One action clock per Lindver. Every 1% HP missing advances
        // these clocks 1% faster; the dimension still runs at 20 TPS.
        double speed = lindver.getAccelerationMultiplier();
        double focus = Math.min(TARGET_PERIOD_TICKS,
                clock.getDouble(TARGET_CHARGE_TAG) + speed);
        // Never chase or reselect mid-combo: a target may dodge the locked strikes.
        if (focus >= TARGET_PERIOD_TICKS && clock.getInt(ATTACK_MODE_TAG) == 0) {
            LivingEntity target = findTarget(level, lindver);
            if (target != null) {
                lindver.setTarget(target);
            } else {
                lindver.setTarget(null);
            }
            focus -= TARGET_PERIOD_TICKS;
        }
        clock.putDouble(TARGET_CHARGE_TAG, focus);
        LindverTacticalAI.observe(lindver);
        // During Dragon Volley charge, keep the grounded idle loop visible.
        // Only its final 10 ticks are owned by the spear-cast animation.
        int actionMode = clock.getInt(ATTACK_MODE_TAG);
        if (actionMode != 0
                && actionMode != ATTACK_AIR_SLASH
                && actionMode != ATTACK_SHADOW_CHAIN
                && actionMode != ATTACK_SWORD_STORM
                && actionMode != ATTACK_FALLING_SWORD
                && actionMode != ATTACK_DIVE_SLAM
                && actionMode != ATTACK_CLAW_FRENZY
                && actionMode != ATTACK_SHADOW_TRAP
                && actionMode != ATTACK_HOMING_BARRAGE
                && actionMode != ATTACK_IMPALE
                && actionMode != ATTACK_AERIAL_ASSAULT
                && actionMode != ATTACK_ULTIMATE_LASER
                && actionMode != ATTACK_ENDER_DRAGON_SHADOW
                && (actionMode != ATTACK_DRAGON_VOLLEY
                        || clock.getDouble(ATTACK_TIME_TAG) >= DRAGON_ANIMATION_START)
                && (actionMode != ATTACK_FALLING_SWORD
                        || clock.getDouble(ATTACK_TIME_TAG)
                        >= LindverFallingSwordSystem.CHARGE_TICKS - 10.0D)
                && !lindver.isCombatAnimationActive()) {
            lindver.setCombatAnimationActive(true);
            lindver.animateSpearStrike();
        }
        // Ground movement is separate from committed attacks and temporary
        // Skill 5 hover. All skills compete by AI weight below.
        if (clock.getInt(ATTACK_MODE_TAG) == 0)
            LindverTacticalAI.pursue(level, lindver, lindver.getTarget());
        tickSpearAttack(level, lindver, lindver.getTarget(), speed);
        // A cast may have begun/finished this tick. Cancel pending ground input now.
        lindver.refreshMovementOwnership();
        if (!lindver.isPhaseFiveShadow() && (lindver.tickCount % 20) == 0) {
            applyWeakeningAura(level, lindver);
        }
    }

    private static void dissolveShadow(ServerLevel level, LindverEntity shade) {
        if (shade.isPhaseFiveUltimateShadow()) ShenronPhase5LindverUltimateShadow.dissolve(level, shade);
        else ShenronPhase5LindverShadow.dissolve(level, shade);
    }

    /** Read-only operator snapshot of all gates shared by linked and solo combat. */
    public static String describeCombatState(LindverEntity body) {
        CompoundTag data = body.getPersistentData();
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(body);
        UUID ownerId = data.hasUUID(ShenronPhase4Controller.OWNER_TAG)
                ? data.getUUID(ShenronPhase4Controller.OWNER_TAG) : null;
        Entity candidate = body.level() instanceof ServerLevel level && ownerId != null
                ? level.getEntity(ownerId) : null;
        LivingEntity target = body.getTarget();
        return String.format(Locale.ROOT,
                " | owner=%s resolved=%s reciprocal=%s missingLoadedTicks=%d NoAI=%s summon=%d stun=%s movement=%s onGround=%s pathDone=%s animating=%s mode=%d time=%.2f recovery=%.2f choices=%d targetUUID=%s LoS=%s",
                ownerId, owner != null,
                candidate instanceof ShenronBossEntity boss ? boss.getPhaseFourLindverUUID() : null,
                data.getInt(OWNER_MISSING_TICKS_TAG), (body.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(body)), body.getSummonTicksRemaining(),
                ShenronStunHandler.isStunned(body), body.getMovementState(), body.onGround(),
                body.getNavigation().isDone(), body.isCombatAnimationActive(), data.getInt(ATTACK_MODE_TAG),
                data.getDouble(ATTACK_TIME_TAG), data.getDouble(SPEAR_CHARGE_TAG),
                getAttackChoiceCounter(body), target == null ? null : target.getUUID(),
                target != null && body.hasLineOfSight(target));
    }

    public static void inheritFocus(ServerLevel level, LindverEntity body, LivingEntity target) {
        if (!LindverTacticalAI.isEnemy(level, body, target)) return;
        body.getPersistentData().putUUID(LAST_ATTACKER_TAG, target.getUUID());
        body.getPersistentData().putLong(LAST_ATTACKER_AT_TAG,
                com.bich.shenron.temporal.TemporalEntityTime.time(body));
        if (!hasActiveAttack(body)) body.setTarget(target);
    }

    /** One cancellation path for owner loss, phase changes and administrative removal. */
    public static boolean interruptForPursuit(ServerLevel level,LindverEntity body) {
        return interruptForPursuit(level,body,false);
    }
    static boolean interruptForPursuit(ServerLevel level,LindverEntity body,boolean overdue) {
        if(body.level()!=level||body.isPhaseFiveShadow()||com.bich.shenron.command.ForceSkillTest.active(body))return false;
        if(!hasActiveAttack(body))return true;
        // Keep the native Laser lifecycle and a launched dragon's bounded locked flight.
        int skill=getCurrentSkillId(body);
        if(!overdue&&(skill==14||skill==13))return false;
        // Normal finish preserves released swords/projectiles and applies native recovery/cooldowns.
        finishAttack(body,body.getPersistentData());
        body.refreshMovementOwnership();
        return !hasActiveAttack(body);
    }

    public static void suspendLinkedBody(ServerLevel level, LindverEntity body) {
        cancelEarlySkills(level, body);
        cancelMidSkills(level, body);
        cancelLateSkills(level, body);
        cancelEnderDragonShadow(body);
        LindverUltimateLaserSystem.finish(body);
        if (hasActiveAttack(body)) finishAttack(body, body.getPersistentData());
        body.setNoGravity(false);
        body.getNavigation().stop();
        body.setTarget(null);
        body.setDeltaMovement(Vec3.ZERO);
        body.refreshMovementOwnership();
    }

    private static LivingEntity findTarget(ServerLevel level, LindverEntity lindver) {
        CompoundTag data = lindver.getPersistentData();
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(lindver);
        long marked = data.getLong(LAST_ATTACKER_AT_TAG);
        UUID attacker = data.hasUUID(LAST_ATTACKER_TAG) && data.contains(LAST_ATTACKER_AT_TAG)
                && now >= marked && now - marked <= 200L
                ? data.getUUID(LAST_ATTACKER_TAG) : null;
        return LindverTacticalAI.selectTarget(level, lindver, attacker);
    }

    /**
     * Two server-authoritative, NON-HOMING attack sequences.
     * Single: teleport beside the victim, slash once for 24 + 2% target Max HP.
     * Combo: five timed slashes (20+2%, 10+1%, 24+4%, 18+3%, 50+8%).
     * Each swing has a fixed facing arc and a 5-block hitbox reach.
     * Lindver corrects its aim during the first 3 windup ticks only; after
     * that the full attack is locked and the victim can dodge its follow-ups.
     *
     * One cast = +2 Rage; its first confirmed hit adds +8 (10 total).
     * Every confirmed hit separately contributes to Death Mark.
     */
    private static void tickSpearAttack(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, double speed) {
        CompoundTag data = lindver.getPersistentData();
        int mode = data.getInt(ATTACK_MODE_TAG);
        if (mode != 0) {
            if (!data.getBoolean(ATTACK_RECORDED_TAG)) {
                rememberAttackChoice(data, mode);
                if(LindverTacticalAI.adaptive(lindver))LindverTacticalAI.behavior(lindver)
                        .started(getCurrentSkillId(lindver),com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
                data.putBoolean(ATTACK_RECORDED_TAG, true);
            }
            advanceAttack(level, lindver, data, mode, speed);
            return;
        }

        double recoveryTarget = data.contains(RECOVERY_TARGET_TAG)
                ? Mth.clamp(data.getDouble(RECOVERY_TARGET_TAG), 12.0D,
                        GROUP_RECOVERY_TICKS)
                : GROUP_RECOVERY_TICKS;
        if(LindverTacticalAI.adaptive(lindver))recoveryTarget=0;
        double recovery = Math.min(recoveryTarget,
                data.getDouble(SPEAR_CHARGE_TAG) + speed);
        data.putDouble(SPEAR_CHARGE_TAG, recovery);
        if (recovery < recoveryTarget) return;
        long now=com.bich.shenron.temporal.TemporalEntityTime.time(lindver);
        if(!LindverTacticalAI.isEnemy(level,lindver,target))return;
        boolean adaptive=LindverTacticalAI.adaptive(lindver);
        var brain=adaptive?LindverTacticalAI.behavior(lindver):null;
        var context=adaptive?LindverTacticalAI.context(lindver,target):null;
        if(adaptive&&!brain.ready(now))return;

        // The ultimate is the only skill paid for with 100 real Rage.
        // It takes priority over the regular weighted-random AI pool.
        if (LindverUltimateLaserSystem.canStart(level,lindver,target)) {
            if(adaptive&&!brain.eligible(14,context,now))return;
            if(!startUltimateWithCoverage(level,lindver,target)){
                if(adaptive)brain.interrupted(now);
                return;
            }
            data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
            data.putInt(ATTACK_MODE_TAG, ATTACK_ULTIMATE_LASER);
            data.putDouble(ATTACK_TIME_TAG, 0.0D);
            data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
            return;
        }

        // Skill systems decide eligibility; these balanced weights decide frequency.
        // Long, disruptive or highly defensive moves are deliberately rarer.
        int meleeWeight = canStartAttack(level, lindver, target)
                ? BASIC_ATTACK_WEIGHT : 0;
        int buffWeight = availableWeight(data, ATTACK_POWER_BUFF,
                LindverPowerBuffSystem.selectionWeight(level, lindver, target),
                POWER_BUFF_WEIGHT, now);
        int slashWeight = availableWeight(data, ATTACK_AIR_SLASH,
                LindverAirSlashSystem.selectionWeight(level, lindver, target),
                AIR_SLASH_WEIGHT, now);
        int dragonWeight = availableWeight(data, ATTACK_DRAGON_VOLLEY,
                LindverDragonVolleySystem.selectionWeight(level, lindver, target),
                DRAGON_VOLLEY_WEIGHT, now);
        int shadowWeight = availableWeight(data, ATTACK_SHADOW_CHAIN,
                LindverShadowChainSystem.selectionWeight(level, lindver, target),
                SHADOW_CHAIN_WEIGHT, now);
        int swordWeight = availableWeight(data, ATTACK_SWORD_STORM,
                LindverSwordStormSystem.selectionWeight(level, lindver, target),
                SWORD_STORM_WEIGHT, now);
        int fallingWeight = availableWeight(data, ATTACK_FALLING_SWORD,
                LindverFallingSwordSystem.selectionWeight(level, lindver, target),
                FALLING_SWORD_WEIGHT, now);
        int diveWeight = availableWeight(data, ATTACK_DIVE_SLAM,
                LindverDiveSlamSystem.selectionWeight(level, lindver, target),
                DIVE_SLAM_WEIGHT, now);
        int clawWeight = availableWeight(data, ATTACK_CLAW_FRENZY,
                LindverClawFrenzySystem.selectionWeight(level, lindver, target),
                CLAW_FRENZY_WEIGHT, now);
        int trapWeight = availableWeight(data, ATTACK_SHADOW_TRAP,
                LindverShadowTrapSystem.selectionWeight(level, lindver, target),
                SHADOW_TRAP_WEIGHT, now);
        int barrageWeight = availableWeight(data, ATTACK_HOMING_BARRAGE,
                LindverHomingBarrageSystem.selectionWeight(level, lindver, target),
                HOMING_BARRAGE_WEIGHT, now);
        int impaleWeight = availableWeight(data, ATTACK_IMPALE,
                LindverImpaleSystem.selectionWeight(level, lindver, target),
                IMPALE_WEIGHT, now);
        int aerialWeight = availableWeight(data, ATTACK_AERIAL_ASSAULT,
                LindverAerialAssaultSystem.selectionWeight(level, lindver, target),
                AERIAL_ASSAULT_WEIGHT, now);
        int dragonShadowWeight = availableWeight(data, ATTACK_ENDER_DRAGON_SHADOW,
                LindverEnderDragonShadowSystem.selectionWeight(level, lindver, target),
                ENDER_DRAGON_SHADOW_WEIGHT, now);

        if(adaptive){
            if(context.rage()==100&&brain.opportunity.active())brain.opportunity.cancel(now);
            if(context.rage()<100&&brain.next()==0&&!brain.opportunity.active()){
                var history=SkillCoverageData.load(data.getCompound(SkillCoverageData.TAG),lindver.getUUID());
                int most=0;
                for(String name:history.skills())most=Math.max(most,history.uses(name));
                int[] ids={2,3,8,11,12};
                int[] nativeWeights={slashWeight,dragonWeight,clawWeight,impaleWeight,aerialWeight};
                double[] ranges={6,9,5,7,18};
                double best=0;int plan=-1;
                for(int i=0;i<ids.length;i++){
                    if(nativeWeights[i]<=0||most<2||history.uses(Integer.toString(ids[i]))*2>=most)continue;
                    double error=Math.abs(lindver.distanceTo(target)-ranges[i]);
                    if(error<2)continue;
                    double priority=(most-history.uses(Integer.toString(ids[i])))/(1+error*.08);
                    if(priority>best){best=priority;plan=i;}
                }
                if(plan>=0)brain.opportunity.prepare(Integer.toString(ids[plan]),ranges[plan],lindver.distanceTo(target),now);
            }
            if(brain.opportunity.waitForMovement(context.distance(),context.height(),now))return;
        }

        // The configured points remain the base priority. Tactical context,
        // recent history and tiny timing variance make the final decision.
        meleeWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_NORMAL, meleeWeight);
        buffWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_POWER_BUFF, buffWeight);
        slashWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_AIR_SLASH, slashWeight);
        dragonWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_DRAGON_VOLLEY, dragonWeight);
        shadowWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_SHADOW_CHAIN, shadowWeight);
        swordWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_SWORD_STORM, swordWeight);
        fallingWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_FALLING_SWORD, fallingWeight);
        diveWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_DIVE_SLAM, diveWeight);
        clawWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_CLAW_FRENZY, clawWeight);
        trapWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_SHADOW_TRAP, trapWeight);
        barrageWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_HOMING_BARRAGE, barrageWeight);
        impaleWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_IMPALE, impaleWeight);
        aerialWeight = tacticalWeight(lindver, target, data, brain, context, now, ATTACK_AERIAL_ASSAULT, aerialWeight);
        dragonShadowWeight = tacticalWeight(lindver, target, data, brain, context, now,
                ATTACK_ENDER_DRAGON_SHADOW, dragonShadowWeight);
        // Stable mapping: skills 2..13, skill 1, then spear. A zero-weight
        // action cannot be selected even if other skills are on cooldown.
        int[] weights = {slashWeight, dragonWeight, shadowWeight, swordWeight,
                fallingWeight, diveWeight, clawWeight, trapWeight, barrageWeight,
                impaleWeight, aerialWeight, dragonShadowWeight, buffWeight, meleeWeight};
        int totalWeight = LindverSkillSelectionRules.totalWeight(weights);
        if (totalWeight <= 0) return;
        SkillCoverage coverage=SkillCoverageData.load(data.getCompound(SkillCoverageData.TAG),lindver.getUUID());
        int selected;
        if(lindver.isPhaseFiveShadow()){
            // Copies retain their original selector, independently of the boss's coverage.
            int[] misses=new int[weights.length];
            String prefix="ShenronVoidLindverEligibleMisses";
            for(int i=0;i<weights.length;i++)misses[i]=data.getInt(prefix+i);
            selected=LindverSkillSelectionRules.choosePriority(weights,misses);
            if(selected<0)return;
            for(int i=0;i<weights.length;i++){
                if(weights[i]>0)data.putInt(prefix+i,i==selected?0:Math.min(4096,Math.max(0,misses[i])+1));
                else data.remove(prefix+i);
            }
        }else{
            selected=LindverSkillSelectionRules.chooseCoverage(weights,coverage,
                    LindverTacticalAI.adaptive(lindver)&&LindverTacticalAI.behavior(lindver).next()!=0,
                    LindverTacticalAI.adaptive(lindver)?LindverTacticalAI.behavior(lindver).next()!=0
                            ?Integer.toString(LindverTacticalAI.behavior(lindver).next())
                            :LindverTacticalAI.behavior(lindver).opportunity.skill():null);
        }
        if(selected<0){
            if(adaptive)data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,lindver.getUUID()));
            return;
        }
        String selectedSkill=LindverSkillSelectionRules.coverageSkill(selected);
        if(adaptive)coverage.attempted(selectedSkill);
        boolean buffApplied=false;
        // Starts may reject a changed condition. Only a committed native mode counts.
        try {
        switch (selected) {
            case 0 -> { startAirSlash(lindver, target, data); return; }
            case 1 -> { startDragonVolley(level, lindver, target, data); return; }
            case 2 -> { startShadowChain(level, lindver, target, data); return; }
            case 3 -> { startSwordStorm(level, lindver, target, data); return; }
            case 4 -> { startFallingSword(level, lindver, target, data); return; }
            case 5 -> { startDiveSlam(level, lindver, target, data); return; }
            case 6 -> { startClawFrenzy(level, lindver, target, data); return; }
            case 7 -> { startShadowTrap(level, lindver, target, data); return; }
            case 8 -> { startHomingBarrage(level, lindver, target, data); return; }
            case 9 -> { startImpale(level, lindver, target, data); return; }
            case 10 -> { startAerialAssault(level, lindver, target, data); return; }
            case 11 -> { startEnderDragonShadow(level, lindver, target, data); return; }
            case 12 -> { /* Instant buff is applied below. */ }
            case 13 -> { /* Melee is committed below. */ }
            default -> { return; }
        }
        if (selected == 12 && LindverPowerBuffSystem.tryCast(level, lindver, target)) {
            buffApplied=true;
            if(LindverTacticalAI.adaptive(lindver)){
                LindverTacticalAI.behavior(lindver).started(1,now);
                LindverTacticalAI.behavior(lindver).finished(1,true,now);
            }
            rememberAttackChoice(data, ATTACK_POWER_BUFF);
            setModeCooldown(data, ATTACK_POWER_BUFF, now);
            data.putDouble(RECOVERY_TARGET_TAG, GROUP_RECOVERY_TICKS);
            data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
            return;
        }
        // An instant-buff eligibility change must not silently turn into a
        // spear strike when a different action was selected.
        if (selected == 12) return;
        if (meleeWeight == 0) return;

        int sequence = data.getInt(ATTACK_SEQUENCE_TAG);
        // Commit a combo only against a nearby and reasonably stationary foe.
        boolean combo = sequence % 3 == 2
                && lindver.distanceToSqr(target) <= 4.4D * 4.4D
                && target.getDeltaMovement().horizontalDistanceSqr() <= 0.35D * 0.35D
                && lindver.hasLineOfSight(target);
        if (!combo && !blinkForSingleSlash(level, lindver, target)
                && !LindverTacticalAI.inSpearArc(lindver, target,
                        LindverTacticalAI.aimAt(lindver, target, 1.5D, false)))
            return;

        // A combo never teleports between hits. The basic slash only teleports
        // BEFORE its windup, then similarly commits to a fixed attack direction.
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, combo ? ATTACK_COMBO : ATTACK_NORMAL);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putBoolean(ATTACK_HIT_RAGE_TAG, false);
        data.putInt(ATTACK_SEQUENCE_TAG, sequence + 1);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.animateSpearStrike();
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_SPEAR, target.position());
        LindverRageSystem.onSkillCast(lindver);
        } finally {
            int skill=getCurrentSkillId(lindver);
            if(adaptive){
                if(buffApplied){
                    coverage.started(selectedSkill,level.getGameTime());
                    coverage.finished(selectedSkill,true,false);
                }else if(selected<12&&skill==selected+2||selected==13&&skill==-1){
                    coverage.begin(selectedSkill);
                    if(skill==9)coverage.release(selectedSkill,level.getGameTime()); // The trap already exists.
                }else{
                    coverage.failed(selectedSkill,"NATIVE_START_REJECTED");
                    brain.interrupted(now);
                }
                data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,lindver.getUUID()));
            }
        }
    }

    private static boolean startUltimateWithCoverage(ServerLevel level,LindverEntity boss,LivingEntity target){
        if(boss.isPhaseFiveShadow()||com.bich.shenron.command.ForceSkillTest.active(boss))
            return LindverUltimateLaserSystem.start(level,boss,target);
        var data=boss.getPersistentData();var coverage=SkillCoverageData.load(data.getCompound(SkillCoverageData.TAG),boss.getUUID());
        coverage.offered("14");coverage.attempted("14");
        boolean started=LindverUltimateLaserSystem.start(level,boss,target);
        if(started)coverage.begin("14");
        else coverage.failed("14","NATIVE_ULTIMATE_BEGIN_REJECTED");
        data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,boss.getUUID()));return started;
    }

    static void recordNativeRelease(LindverEntity boss,int skill){
        if (skill == -1 || skill == 2 || skill == 3 || skill == 8 || skill == 13) {
            Vec3 focus = boss.position().add(boss.getLookAngle().scale(1.5));
            ArenaResonance.impact(boss, ArenaResonanceProfile.lindver(skill), focus);
        }
        if(boss.level().isClientSide||!LindverTacticalAI.adaptive(boss))return;
        var data=boss.getPersistentData();
        String name=skill==-1?"MELEE":Integer.toString(skill);
        var tag=data.getCompound(SkillCoverageData.TAG);
        var state=tag.getCompound(name);
        if(!state.getBoolean("Active")||state.getBoolean("Released"))return;
        var coverage=SkillCoverageData.load(tag,boss.getUUID());
        coverage.release(name,boss.level().getGameTime());
        data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,boss.getUUID()));
    }

    /** Called once by native channels when they release their owned state. */
    public static void recordNativeOutcome(LindverEntity boss,int skill,boolean completed){
        ArenaResonance.finish(boss, ArenaResonanceProfile.lindver(skill), completed, 0);
        if(boss.level().isClientSide||boss.isPhaseFiveShadow()||com.bich.shenron.command.ForceSkillTest.active(boss))return;
        var data=boss.getPersistentData();var coverage=SkillCoverageData.load(data.getCompound(SkillCoverageData.TAG),boss.getUUID());
        String name=Integer.toString(skill);
        if(!coverage.state(name).active)return;
        LindverTacticalAI.behavior(boss).finished(skill,completed&&coverage.state(name).released,
                com.bich.shenron.temporal.TemporalEntityTime.time(boss));
        coverage.finished(name,completed,false);
        data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,boss.getUUID()));
    }

    private static int tacticalWeight(LindverEntity lindver, LivingEntity target,
                                      CompoundTag data, LindverSkillSelectionRules.Behavior brain,
                                      LindverSkillSelectionRules.Context context,long now,int mode,int baseWeight) {
        if (baseWeight <= 0 || target == null || !target.isAlive()) return 0;
        double distance = lindver.distanceTo(target);
        boolean movingFast = target.getDeltaMovement().horizontalDistanceSqr() > 0.055D;
        boolean airborne = !target.onGround();
        boolean blocking = target instanceof Player player && player.isBlocking();
        double factor = 1.0D;

        switch (mode) {
            case ATTACK_NORMAL -> factor *= distance <= 6.0D ? 1.55D : 0.55D;
            case ATTACK_AIR_SLASH -> factor *= distance >= 9.0D ? 1.45D
                    : distance < 4.0D ? 0.45D : 1.0D;
            case ATTACK_DRAGON_VOLLEY -> factor *= distance >= 11.0D || airborne
                    ? 1.65D : distance < 5.0D ? 0.45D : 1.0D;
            case ATTACK_SHADOW_CHAIN -> factor *= distance <= 13.0D ? 1.45D : 0.72D;
            case ATTACK_SWORD_STORM -> factor *= distance >= 5.0D && distance <= 18.0D
                    ? 1.45D : 0.78D;
            case ATTACK_FALLING_SWORD -> factor *= (!movingFast || blocking) ? 1.55D : 0.62D;
            case ATTACK_DIVE_SLAM -> factor *= distance >= 7.0D || airborne ? 1.45D : 0.82D;
            case ATTACK_CLAW_FRENZY -> factor *= distance <= 8.0D ? 1.8D : 0.72D;
            case ATTACK_SHADOW_TRAP -> factor *= distance <= 7.0D || movingFast ? 1.65D : 0.9D;
            case ATTACK_HOMING_BARRAGE -> factor *= movingFast || distance >= 10.0D
                    ? 1.55D : 0.82D;
            case ATTACK_IMPALE -> factor *= distance >= 4.0D && distance <= 14.0D
                    ? (blocking ? 1.8D : 1.4D) : 0.7D;
            case ATTACK_AERIAL_ASSAULT -> factor *= distance >= 9.0D || airborne ? 1.5D : 0.8D;
            case ATTACK_ENDER_DRAGON_SHADOW -> factor *= distance >= 10.0D
                    ? (movingFast || !lindver.hasLineOfSight(target) ? 1.65D : 1.35D)
                    : 0.62D;
            case ATTACK_POWER_BUFF -> factor *= distance >= 8.0D ? 1.2D
                    : distance < 4.0D ? 0.55D : 0.9D;
            default -> { }
        }

        if (mode == data.getInt(LAST_ATTACK_MODE_TAG)) factor *= 0.08D;
        else if (mode == data.getInt(PREVIOUS_ATTACK_MODE_TAG)) factor *= 0.45D;
        if(brain!=null){
            int skill=mode==ATTACK_NORMAL?-1:mode==ATTACK_POWER_BUFF?1:
                    mode==ATTACK_ENDER_DRAGON_SHADOW?13:mode-1;
            factor*=brain.weight(skill,context,now);
        }
        if(factor<=0)return 0;
        factor *= 0.90D + lindver.getRandom().nextDouble() * 0.20D;
        return Math.max(1, (int) Math.round(baseWeight * factor));
    }

    private static int availableWeight(CompoundTag data, int mode, int eligibility,
                                       int balancedWeight, long now) {
        return LindverSkillSelectionRules.eligibleWeight(balancedWeight, eligibility,
                isModeReady(data, mode, now));
    }

    private static boolean isModeReady(CompoundTag data, int mode, long now) {
        String key = MODE_COOLDOWN_PREFIX + mode;
        return !data.contains(key)
                || LindverCombatRules.timerExpired(now, data.getLong(key));
    }

    private static void setModeCooldown(CompoundTag data, int mode, long now) {
        int ticks = modeCooldownTicks(mode);
        if (ticks > 0) data.putLong(MODE_COOLDOWN_PREFIX + mode, now + ticks);
    }

    private static int modeCooldownTicks(int mode) {
        int base = switch (mode) {
            case ATTACK_AIR_SLASH -> 70;
            case ATTACK_DRAGON_VOLLEY -> 180;
            case ATTACK_SHADOW_CHAIN, ATTACK_SHADOW_TRAP -> 140;
            case ATTACK_SWORD_STORM -> 180;
            case ATTACK_FALLING_SWORD -> 240;
            case ATTACK_DIVE_SLAM -> 120;
            case ATTACK_CLAW_FRENZY -> 100;
            case ATTACK_HOMING_BARRAGE -> 220;
            case ATTACK_IMPALE -> 160;
            case ATTACK_AERIAL_ASSAULT -> 1200;
            case ATTACK_ENDER_DRAGON_SHADOW -> 260;
            case ATTACK_POWER_BUFF -> 320;
            default -> 0;
        };
        // This cooldown starts after native execution; telegraphs and hit timings stay intact.
        return base == 0 ? 0 : Math.max(12, Math.round(base * .32F));
    }

    private static void rememberAttackChoice(CompoundTag data, int mode) {
        int last = data.getInt(LAST_ATTACK_MODE_TAG);
        if (last != 0) data.putInt(PREVIOUS_ATTACK_MODE_TAG, last);
        data.putInt(LAST_ATTACK_MODE_TAG, mode);
        data.putLong(ATTACK_CHOICE_COUNTER_TAG,
                data.getLong(ATTACK_CHOICE_COUNTER_TAG) + 1L);
    }

    /** A telegraphed, straight skill; direction freezes before release. */
    private static void startAirSlash(LindverEntity lindver, LivingEntity target,
                                      CompoundTag data) {
        if (!(lindver.level() instanceof ServerLevel level)
                || (!com.bich.shenron.command.ForceSkillTest.active(lindver) && LindverAirSlashSystem.selectionWeight(level, lindver, target) == 0)) return;
        data.putLong(EARLY_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 51L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_AIR_SLASH);
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_AIR_SLASH, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        saveAirSlashAim(data, LindverAirSlashSystem.computeAim(lindver, target, data.getFloat(ATTACK_FACING_TAG)));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.setAirSlashPose(0.0D, data.getFloat(ATTACK_FACING_TAG));
        lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_AIR_SLASH);
        LindverRageSystem.onSkillCast(lindver);
    }

    /** A fixed three-second charge, with an unmistakable last-half-second cast. */
    private static void startDragonVolley(ServerLevel level, LindverEntity lindver,
                                          LivingEntity target, CompoundTag data) {
        if ((!com.bich.shenron.command.ForceSkillTest.active(lindver) && LindverDragonVolleySystem.selectionWeight(level, lindver, target) == 0)) return;
        data.putLong(EARLY_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 101L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_DRAGON_VOLLEY);
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_DRAGON_VOLLEY, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        saveDragonAim(data, LindverDragonVolleySystem.computeDirection(lindver, target));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_DRAGON_CHARGE);
        LindverRageSystem.onSkillCast(lindver);
        level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.2F, 0.68F);
    }

    /** Five-stage dash skill; only the server-owned system may deal damage. */
    private static void startShadowChain(ServerLevel level, LindverEntity lindver,
                                         LivingEntity target, CompoundTag data) {
        if (!LindverShadowChainSystem.start(level, lindver, target)) return;
        data.putLong(EARLY_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 134L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SHADOW_CHAIN);
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_SHADOW_CHAIN, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_SHADOW_CHAIN);
    }

    /** Skill 5: timed ascent, eight orbiting 3D blades, sequential straight launches. */
    private static void startSwordStorm(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverSwordStormSystem.start(level, lindver, target)) return;
        data.putLong(MID_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 144L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SWORD_STORM);
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_SWORD_STORM, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 6: a full six-second giant-sword channel, then one falling AoE. */
    private static void startFallingSword(ServerLevel level, LindverEntity lindver,
                                         LivingEntity target, CompoundTag data) {
        if (!LindverFallingSwordSystem.start(level, lindver, target)) return;
        data.putLong(MID_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 190L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_FALLING_SWORD);
        ArenaResonance.begin(lindver, ArenaResonanceProfile.LINDVER_FALLING_SWORD, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 7: collision-tested leap and one locked-position physical impact. */
    private static void startDiveSlam(ServerLevel level, LindverEntity lindver,
                                      LivingEntity target, CompoundTag data) {
        if (!LindverDiveSlamSystem.start(level, lindver, target)) return;
        data.putLong(MID_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 76L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_DIVE_SLAM);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                lindver.getYRot());
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 8: four Void claw hits, available only under 30% Lindver HP. */
    private static void startClawFrenzy(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverClawFrenzySystem.start(level, lindver, target)) return;
        data.putLong(MID_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 105L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_CLAW_FRENZY);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                lindver.getYRot());
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 9: evasive backward dash; trap persists 6 real seconds. */
    private static void startShadowTrap(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverShadowTrapSystem.start(level, lindver, target)) return;
        data.putLong(LATE_CAST_START, com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        data.putLong(LATE_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 52L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SHADOW_TRAP);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 10: invulnerable ascent, 5x5 homing orbs, locked target slam. */
    private static void startHomingBarrage(ServerLevel level, LindverEntity lindver,
                                           LivingEntity target, CompoundTag data) {
        if (!LindverHomingBarrageSystem.start(level, lindver, target)) return;
        data.putLong(LATE_CAST_START, com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        data.putLong(LATE_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 146L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_HOMING_BARRAGE);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 11: committed rush, 3 seconds impaled, physical throw. */
    private static void startImpale(ServerLevel level, LindverEntity lindver,
                                    LivingEntity target, CompoundTag data) {
        if (!LindverImpaleSystem.start(level, lindver, target)) return;
        data.putLong(LATE_CAST_START, com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        data.putLong(LATE_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) + 108L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_IMPALE);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 0.0D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 12: forty WORLD seconds of flying, with a shield-dependent cancel. */
    private static void startAerialAssault(ServerLevel level, LindverEntity caster,
                                           LivingEntity target, CompoundTag data) {
        if (!LindverAerialAssaultSystem.start(level, caster, target)) return;
        data.putLong(LATE_CAST_START, com.bich.shenron.temporal.TemporalEntityTime.time(caster));
        data.putLong(LATE_CAST_DEADLINE, com.bich.shenron.temporal.TemporalEntityTime.time(caster) + 840L);
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_AERIAL_ASSAULT);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
    }

    /** Skill 13: 100-point, terrain-piercing Ender Dragon shadow. */
    private static void startEnderDragonShadow(ServerLevel level, LindverEntity caster,
                                               LivingEntity target, CompoundTag data) {
        if (!LindverEnderDragonShadowSystem.start(level, caster, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_ENDER_DRAGON_SHADOW);
        ArenaResonance.begin(caster, ArenaResonanceProfile.LINDVER_ENDER_DRAGON_SHADOW, target.position());
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(caster, target, 1.5D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        caster.getNavigation().stop();
        caster.setCombatAnimationActive(false);
    }

    private static void saveDragonAim(CompoundTag data, Vec3 direction) {
        data.putDouble(DRAGON_AIM_X, direction.x);
        data.putDouble(DRAGON_AIM_Y, direction.y);
        data.putDouble(DRAGON_AIM_Z, direction.z);
        // The visible facing and the locked projectile vector use the same horizontal axis.
        if (LindverEarlySkillRules.validVector(direction.x, direction.y, direction.z)
                && direction.horizontalDistanceSqr() > 0.0025D)
            data.putFloat(ATTACK_FACING_TAG,
                    (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
    }

    private static void saveAirSlashAim(CompoundTag data, LindverAirSlashSystem.Aim aim) {
        Vec3 direction = aim.direction();
        data.putDouble(AIR_AIM_X, direction.x);
        data.putDouble(AIR_AIM_Y, direction.y);
        data.putDouble(AIR_AIM_Z, direction.z);
        data.putFloat(ATTACK_FACING_TAG, aim.yaw());
    }

    private static boolean canStartAttack(ServerLevel level, LindverEntity lindver,
                                          LivingEntity target) {
        return LindverTacticalAI.isEnemy(level, lindver, target)
                && lindver.distanceToSqr(target) <= 16.0D * 16.0D
                && (lindver.hasLineOfSight(target)
                        || lindver.distanceToSqr(target) > 6.0D * 6.0D);
    }

    /** Single-attack teleport; no teleport between combo strikes. */
    private static boolean blinkForSingleSlash(ServerLevel level, LindverEntity lindver,
                                               LivingEntity target) {
        if(LindverTacticalAI.adaptive(lindver))return false;
        return LindverTacticalAI.blinkNear(level, lindver, target, true);
    }

    private static void advanceAttack(ServerLevel level, LindverEntity lindver,
                                      CompoundTag data, int mode, double speed) {
        if (mode == ATTACK_ULTIMATE_LASER) {
            LindverUltimateLaserSystem.advance(level, lindver);
            if (!LindverUltimateLaserSystem.isActive(lindver)) finishAttack(lindver, data);
            return;
        }
        // Aerial Assault is a long live pursuit, so it may switch to the latest
        // valid aggressor. Short committed attacks keep their locked victim.
        if (mode == ATTACK_AERIAL_ASSAULT && !lindver.isPhaseFiveShadow()
                && ((lindver.tickCount % 10) == 0
                || !LindverTacticalAI.isEnemy(level, lindver, lindver.getTarget()))) {
            LivingEntity latest = findTarget(level, lindver);
            if (LindverTacticalAI.isEnemy(level, lindver, latest)) {
                data.putUUID(ATTACK_VICTIM_TAG, latest.getUUID());
                lindver.setTarget(latest);
            }
        }
        LivingEntity target = null;
        if (data.hasUUID(ATTACK_VICTIM_TAG)) {
            Entity found = level.getEntity(data.getUUID(ATTACK_VICTIM_TAG));
            if (found instanceof LivingEntity living) target = living;
        }
        // A launched Skill 13 belongs to its locked flight, not the original victim.
        if (mode == ATTACK_ENDER_DRAGON_SHADOW) {
            double previous = data.getDouble(ATTACK_TIME_TAG);
            double elapsed = previous + Math.max(1.0D, Math.min(1.99D, speed));
            data.putDouble(ATTACK_TIME_TAG, elapsed);
            LindverEnderDragonShadowSystem.advance(
                    level, lindver, target, previous, elapsed);
            if (!LindverEnderDragonShadowSystem.isActive(lindver))
                finishAttack(lindver, data);
            return;
        }

        if (target == null || !target.isAlive() || !target.level().equals(level)
                ||(LindverTacticalAI.adaptive(lindver)&&mode!=ATTACK_AERIAL_ASSAULT&&lindver.getTarget()!=target)
                || ((mode == ATTACK_AIR_SLASH || mode == ATTACK_DRAGON_VOLLEY || mode == ATTACK_SHADOW_CHAIN
                        || mode == ATTACK_SWORD_STORM || mode == ATTACK_FALLING_SWORD
                        || mode == ATTACK_DIVE_SLAM || mode == ATTACK_CLAW_FRENZY
                        || mode == ATTACK_SHADOW_TRAP || mode == ATTACK_HOMING_BARRAGE || mode == ATTACK_IMPALE)
                    && !LindverTacticalAI.isEnemy(level, lindver, target))) {
            finishAttack(lindver, data);
            return;
        }

        if (mode == ATTACK_AERIAL_ASSAULT) {
            data.putDouble(ATTACK_TIME_TAG, Math.max(0L, com.bich.shenron.temporal.TemporalEntityTime.time(lindver) - data.getLong(LATE_CAST_START)));
            LindverAerialAssaultSystem.advance(level, lindver, target);
            if (!LindverAerialAssaultSystem.isActive(lindver)) finishAttack(lindver, data);
            return;
        }

        // First windup only: settle aim before the attack is committed.
        // No tracking, teleporting or target switching between combo hits.
        lindver.getNavigation().stop();
        double previous = data.getDouble(ATTACK_TIME_TAG);
        if (mode == ATTACK_FALLING_SWORD
                && previous < LindverFallingSwordSystem.CHARGE_TICKS) {
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        } else if (mode == ATTACK_DRAGON_VOLLEY && previous < DRAGON_ANIMATION_START) {
            // Charging is NOT a homing projectile. Aim settles before release.
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
            saveDragonAim(data, LindverDragonVolleySystem.computeDirection(lindver, target));
        } else if (mode != ATTACK_DIVE_SLAM
                && mode != ATTACK_CLAW_FRENZY
                && mode != ATTACK_SHADOW_TRAP
                && mode != ATTACK_HOMING_BARRAGE
                && mode != ATTACK_IMPALE && previous < 3.0D) {
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
            if (mode == ATTACK_AIR_SLASH)
                saveAirSlashAim(data, LindverAirSlashSystem.computeAim(lindver, target, data.getFloat(ATTACK_FACING_TAG)));
        }
        float lockedYaw = data.getFloat(ATTACK_FACING_TAG);
        lindver.setYRot(lockedYaw);
        lindver.setYBodyRot(lockedYaw);
        lindver.setYHeadRot(lockedYaw);
        // Hold horizontal position but never suspend the boss in mid-air.
        lindver.setDeltaMovement(0.0D, lindver.getDeltaMovement().y, 0.0D);
        // Precise 3s / 6s world-time channels. Other attacks accelerate
        // by HP loss, and the giant blade's FALL speed accelerates too.
        double elapsed = previous + (mode == ATTACK_DRAGON_VOLLEY
                || mode == ATTACK_FALLING_SWORD
                ? 1.0D : Math.max(1.0D, Math.min(1.99D, speed)));
        data.putDouble(ATTACK_TIME_TAG, elapsed);

        if (mode == ATTACK_NORMAL) {
            if (previous < NORMAL_HIT_TICK && elapsed >= NORMAL_HIT_TICK) {
                recordNativeRelease(lindver,-1);
                applySlash(level, lindver, data, target, 24.0D, 0.02D, 0, false);
            }
            if (elapsed >= NORMAL_FINISH_TICK) finishAttack(lindver, data);
        } else if (mode == ATTACK_AIR_SLASH) {
            lindver.setAirSlashPose(elapsed, lockedYaw);
            if (previous < LindverAirSlashSystem.RELEASE_TICK && elapsed >= LindverAirSlashSystem.RELEASE_TICK) {
                Vec3 lockedDirection = new Vec3(data.getDouble(AIR_AIM_X),
                        data.getDouble(AIR_AIM_Y), data.getDouble(AIR_AIM_Z));
                LindverAirSlashSystem.launch(level, lindver, lockedDirection, lockedYaw);
            }
            if (elapsed >= NORMAL_FINISH_TICK) finishAttack(lindver, data);
        } else if (mode == ATTACK_DRAGON_VOLLEY) {
            if (elapsed <= LindverDragonVolleySystem.CHARGE_TICKS)
                LindverDragonVolleySystem.emitCharge(level, lindver, elapsed);
            if (previous < DRAGON_ANIMATION_START
                    && elapsed >= DRAGON_ANIMATION_START) {
                lindver.setCombatAnimationActive(true);
                lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_DRAGON_RELEASE);
            }
            if (previous < LindverDragonVolleySystem.CHARGE_TICKS
                    && elapsed >= LindverDragonVolleySystem.CHARGE_TICKS) {
                Vec3 locked = new Vec3(data.getDouble(DRAGON_AIM_X),
                        data.getDouble(DRAGON_AIM_Y), data.getDouble(DRAGON_AIM_Z));
                LindverDragonVolleySystem.launchVolley(level, lindver, locked);
            }
            if (elapsed >= DRAGON_CAST_FINISH) finishAttack(lindver, data);
        } else if (mode == ATTACK_SHADOW_CHAIN) {
            LindverShadowChainSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverShadowChainSystem.isActive(lindver)
                    || elapsed >= LindverShadowChainSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_SWORD_STORM) {
            LindverSwordStormSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverSwordStormSystem.isActive(lindver)
                    || elapsed >= LindverSwordStormSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_FALLING_SWORD) {
            LindverFallingSwordSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverFallingSwordSystem.isActive(lindver)
                    || elapsed >= LindverFallingSwordSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_DIVE_SLAM) {
            LindverDiveSlamSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverDiveSlamSystem.isActive(lindver)
                    || elapsed >= LindverDiveSlamSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_CLAW_FRENZY) {
            LindverClawFrenzySystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverClawFrenzySystem.isActive(lindver)
                    || elapsed >= LindverClawFrenzySystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_SHADOW_TRAP) {
            LindverShadowTrapSystem.advance(level, lindver, previous, elapsed);
            if (!LindverShadowTrapSystem.isActive(lindver)
                    || elapsed >= LindverShadowTrapSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_HOMING_BARRAGE) {
            LindverHomingBarrageSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverHomingBarrageSystem.isActive(lindver)
                    || elapsed >= LindverHomingBarrageSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_IMPALE) {
            LindverImpaleSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverImpaleSystem.isActive(lindver))
                finishAttack(lindver, data);
        } else if (mode == ATTACK_COMBO) {
            for (int stage = 0; stage < COMBO_HIT_TICKS.length; stage++) {
                double animationTick = stage * 11.0D;
                if (stage > 0 && previous < animationTick && elapsed >= animationTick)
                    lindver.animateSpearStrike();
                if (previous < COMBO_HIT_TICKS[stage]
                        && elapsed >= COMBO_HIT_TICKS[stage]) {
                    if(stage==0)recordNativeRelease(lindver,-1);
                    applySlash(level, lindver, data, target,
                            COMBO_BASE_DAMAGE[stage], COMBO_MAX_HP_RATIO[stage],
                            stage, true);
                }
            }
            if (elapsed >= COMBO_FINISH_TICK) finishAttack(lindver, data);
        } else {
            finishAttack(lindver, data);
        }
    }

    /** Only Skill 13 is reset here; saved non-persistent projectiles cannot resume on world load. */
    public static void cancelEnderDragonShadow(LindverEntity lindver) {
        if (lindver == null || !(lindver.level() instanceof ServerLevel level)) return;
        if (getCurrentSkillId(lindver) == 13) finishAttack(lindver, lindver.getPersistentData());
        else LindverEnderDragonShadowSystem.finish(level, lindver);
    }

    /** Skill 13's raw 30 + 2% Max HP formula, with the existing synchronous reflection guard. */
    public static boolean dealDragonShadowPhysicalDamage(LindverEntity lindver,
                                                          LivingEntity victim, float damage) {
        if (!Float.isFinite(damage) || damage <= 0.0F || !victim.isAlive()
                || !(lindver.level() instanceof ServerLevel level)
                || !LindverTacticalAI.isEnemy(level, lindver, victim)) return false;
        UUID previous = ATTACKER_IN_PROGRESS.get();
        ATTACKER_IN_PROGRESS.set(lindver.getUUID());
        try {
            return victim.hurt(lindver.damageSources().mobAttack(lindver), damage);
        } finally {
            if (previous == null) ATTACKER_IN_PROGRESS.remove();
            else ATTACKER_IN_PROGRESS.set(previous);
        }
    }

    /** Physical damage with the same reflection guard as Lindver's spear. */
    public static boolean dealAttributedPhysicalDamage(LindverEntity lindver,
                                                       LivingEntity victim, float damage) {
        return dealAttributedDamage(lindver, victim,
                lindver.damageSources().mobAttack(lindver), damage);
    }

    /** Applies any Lindver damage source while preserving reflection attribution. */
    public static boolean dealAttributedDamage(LindverEntity lindver,
                                               LivingEntity victim,
                                               DamageSource source, float damage) {
        if (!Float.isFinite(damage) || damage <= 0.0F || !victim.isAlive()
                || !(lindver.level() instanceof ServerLevel level)
                || !LindverTacticalAI.isEnemy(level, lindver, victim)) return false;
        float scaledDamage = (float) Math.min(Float.MAX_VALUE,
                LindverCombatRules.scaleMeleeBase(damage,
                        lindver.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        if (!Float.isFinite(scaledDamage) || scaledDamage <= 0.0F) return false;
        UUID previous = ATTACKER_IN_PROGRESS.get();
        ATTACKER_IN_PROGRESS.set(lindver.getUUID());
        try {
            return victim.hurt(source, scaledDamage);
        } finally {
            if (previous == null) ATTACKER_IN_PROGRESS.remove();
            else ATTACKER_IN_PROGRESS.set(previous);
        }
    }

    /** Ultimate's explicit cap bypass: one raw Void budget, never melee/power scaling.
     * Direct health/absorption mutation intentionally skips hurt reducers, caps, i-frames,
     * shield/parry and totem hooks. Combat attribution/death still use the Void source.
     * Keep the reflection guard active through setHealth, combat tracking AND death callbacks.
     */
    public static boolean dealUltimateVoidDamage(LindverEntity caster, LivingEntity victim,
                                                  DamageSource source, float amount) {
        if (caster.level().isClientSide || !Float.isFinite(amount) || amount <= 0
                || !victim.isAlive() || !(caster.level() instanceof ServerLevel level)
                || !LindverTacticalAI.isEnemy(level, caster, victim)) return false;
        UUID previous = ATTACKER_IN_PROGRESS.get();
        ATTACKER_IN_PROGRESS.set(caster.getUUID());
        try {
            float before = victim.getHealth();
            float absorption = Math.max(0, victim.getAbsorptionAmount());
            float after = LindverUltimateLaserRules.healthAfter(before, absorption, amount);
            victim.setAbsorptionAmount(Math.max(0, absorption - amount));
            victim.setLastHurtByMob(caster);
            if (before > after) {
                victim.getCombatTracker().recordDamage(source, before - after);
                victim.setHealth(after);
                victim.hurtMarked = true;
                com.bich.shenron.command.CommandImmortality.record(victim, Math.max(0, amount - absorption));
                if (victim.getHealth() <= 0) victim.die(source);
            }
            return before > after || absorption > victim.getAbsorptionAmount();
        } finally {
            if (previous == null) ATTACKER_IN_PROGRESS.remove();
            else ATTACKER_IN_PROGRESS.set(previous);
        }
    }

    /** Idempotent cleanup also clears a mode saved without its runtime channel. */
    public static void cancelUltimate(LindverEntity caster) {
        if (caster.level().isClientSide) return;
        if (caster.getPersistentData().getInt(ATTACK_MODE_TAG) == ATTACK_ULTIMATE_LASER)
            finishAttack(caster, caster.getPersistentData());
        else LindverUltimateLaserSystem.finish(caster);
    }

    /** Starts the hit-rate cooldown only after shield/HP handling accepted a hit. */
    public static void recordSuccessfulIncomingDamage(LindverEntity lindver) {
        if (lindver != null && !lindver.level().isClientSide)
            lindver.getPersistentData().putLong(LAST_DAMAGE_TICK_TAG,
                    com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
    }

    /**
     * Collision is evaluated at the real impact tick against the victim's
     * bounding box and the arc locked before the first strike. No homing.
     */
    private static void applySlash(ServerLevel level, LindverEntity lindver, CompoundTag data,
                                   LivingEntity target, double base, double hpRatio,
                                   int stage, boolean combo) {
        if (!LindverTacticalAI.isEnemy(level, lindver, target)
                || !lindver.hasLineOfSight(target)
                || !LindverTacticalAI.inSpearArc(lindver, target,
                        data.getFloat(ATTACK_FACING_TAG)))
            return;

        float yaw = data.getFloat(ATTACK_FACING_TAG);
        var weapon = CastingSockets.lindver(lindver, "spear_attack", NORMAL_HIT_TICK,
                CastingSockets.Socket.WEAPON_TIP, yaw, 0, 0, 0);
        Vec3 grip = weapon.point().subtract(weapon.axis().scale(
                com.bich.shenron.entity.LindverWeaponDefinition.NATIVE_TIP * lindver.getScale()));
        Vec3 contact = target.getBoundingBox().clip(grip, weapon.point()).orElseGet(() -> {
            var bounds = target.getBoundingBox();
            var tip = weapon.point();
            return new Vec3(Math.clamp(tip.x, bounds.minX, bounds.maxX),
                    Math.clamp(tip.y, bounds.minY, bounds.maxY), Math.clamp(tip.z, bounds.minZ, bounds.maxZ));
        });
        if (level.clip(new net.minecraft.world.level.ClipContext(grip, contact,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, lindver)).getType()
                == net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        CastingDebug.trace(lindver, grip, contact, 0);

        float damage = (float) Math.min(Float.MAX_VALUE,
                base + Math.max(0.0D, target.getMaxHealth()) * hpRatio);
        if (!Float.isFinite(damage) || damage <= 0.0F) return;

        // Minecraft's usual 10-tick hit i-frames must not silently swallow
        // the combo's 2nd..5th strikes, especially with the HP-speed passive.
        int oldInvulnerable = target.invulnerableTime;
        if (combo && stage > 0) target.invulnerableTime = 0;
        boolean landed;
        try {
            landed = dealAttributedDamage(lindver, target,
                    lindver.damageSources().mobAttack(lindver), damage);
        } finally {
            if (combo && stage > 0)
                target.invulnerableTime = Math.max(oldInvulnerable,
                        target.invulnerableTime);
        }
        if (!landed) return;

        if (!data.getBoolean(ATTACK_HIT_RAGE_TAG)) {
            LindverRageSystem.onSkillHit(lindver);
            data.putBoolean(ATTACK_HIT_RAGE_TAG, true);
        }

        if (lindver.isPhaseFiveShadow()) SkillMomentPacket.instant(level, SkillMomentPacket.Kind.AFTERGLOW,
                target.getId(), lindver.position(), contact, target.getBbWidth());
        double midY = contact.y;
        if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                contact.x, midY, contact.z, combo ? 6 : 4,
                0.4D, 0.42D, 0.4D, 0.02D);
        if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.CRIT,
                target.getX(), midY, target.getZ(), combo ? 13 : 8,
                0.3D, 0.35D, 0.3D, 0.11D);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE,
                combo ? 1.1F : 0.9F, 1.16F - stage * 0.07F);

        if (combo && stage == 3) {
            // Fourth strike: a light upward launch, not a hard knockback.
            Vec3 motion = target.getDeltaMovement();
            target.setDeltaMovement(motion.x * 0.6D,
                    Math.max(0.42D, motion.y), motion.z * 0.6D);
            target.hurtMarked = true;
            if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.CLOUD,
                    target.getX(), target.getY() + 0.25D, target.getZ(),
                    16, 0.35D, 0.14D, 0.35D, 0.08D);
        } else if (combo && stage == 4) {
            // Fifth strike: drive the launched enemy back into the ground.
            Vec3 motion = target.getDeltaMovement();
            target.setDeltaMovement(motion.x * 0.3D,
                    Math.min(-0.85D, motion.y - 0.65D), motion.z * 0.3D);
            target.hurtMarked = true;
            if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.EXPLOSION,
                    target.getX(), target.getY() + 0.2D, target.getZ(),
                    3, 0.4D, 0.12D, 0.4D, 0.02D);
            if (!lindver.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.CLOUD,
                    target.getX(), target.getY() + 0.1D, target.getZ(),
                    32, 0.8D, 0.15D, 0.8D, 0.15D);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.7F, 1.55F);
        }
    }

    private static void finishAttack(LindverEntity lindver, CompoundTag data) {
        int finishedMode = data.getInt(ATTACK_MODE_TAG);
        if(finishedMode!=0){
            double elapsed=data.getDouble(ATTACK_TIME_TAG);
            double end=switch(finishedMode){
                case ATTACK_NORMAL,ATTACK_AIR_SLASH -> NORMAL_FINISH_TICK;
                case ATTACK_COMBO -> COMBO_FINISH_TICK;
                case ATTACK_DRAGON_VOLLEY -> DRAGON_CAST_FINISH;
                case ATTACK_SHADOW_CHAIN -> LindverShadowChainSystem.FINISH_TICK;
                case ATTACK_SWORD_STORM -> LindverSwordStormSystem.FINISH_TICK;
                case ATTACK_FALLING_SWORD -> LindverFallingSwordSystem.FINISH_TICK;
                case ATTACK_DIVE_SLAM -> LindverDiveSlamSystem.FINISH_TICK;
                case ATTACK_CLAW_FRENZY -> LindverClawFrenzySystem.FINISH_TICK;
                case ATTACK_SHADOW_TRAP -> LindverShadowTrapSystem.FINISH_TICK;
                case ATTACK_HOMING_BARRAGE -> LindverHomingBarrageSystem.FINISH_TICK;
                default -> 0;
            };
            if(end>0){
                int id=getCurrentSkillId(lindver);String name=id==-1?"MELEE":Integer.toString(id);
                boolean completed=elapsed>=end&&lindver.isAlive()&&!ShenronStunHandler.isStunned(lindver);
                int flight = switch (id) { case 2, 3, 5, 6, 9, 10 -> 100; default -> 0; };
                ArenaResonance.finish(lindver, ArenaResonanceProfile.lindver(id), completed, flight);
                if (LindverTacticalAI.adaptive(lindver)) {
                    var coverage=SkillCoverageData.load(data.getCompound(SkillCoverageData.TAG),lindver.getUUID());
                    LindverTacticalAI.behavior(lindver).finished(id,completed&&coverage.state(name).released,
                            com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
                    coverage.finished(name,completed,data.getBoolean(ATTACK_HIT_RAGE_TAG));
                    data.put(SkillCoverageData.TAG,SkillCoverageData.save(coverage,lindver.getUUID()));
                }
            }
        }
        setModeCooldown(data, finishedMode, com.bich.shenron.temporal.TemporalEntityTime.time(lindver));
        if (finishedMode == ATTACK_AERIAL_ASSAULT)
            LindverAerialAssaultSystem.finish(lindver);
        if (finishedMode == ATTACK_ENDER_DRAGON_SHADOW
                && lindver.level() instanceof ServerLevel shadowLevel)
            LindverEnderDragonShadowSystem.finish(shadowLevel, lindver);
        if (finishedMode == ATTACK_ULTIMATE_LASER)
            LindverUltimateLaserSystem.finish(lindver);
        if (finishedMode == ATTACK_IMPALE)
            LindverImpaleSystem.finish(lindver);
        // Saved late casts can lose their native, nonpersistent channel on reload.
        if(finishedMode==ATTACK_IMPALE||finishedMode==ATTACK_AERIAL_ASSAULT
                ||finishedMode==ATTACK_ENDER_DRAGON_SHADOW||finishedMode==ATTACK_ULTIMATE_LASER)
            recordNativeOutcome(lindver,getCurrentSkillId(lindver),false);
        if (finishedMode == ATTACK_HOMING_BARRAGE)
            LindverHomingBarrageSystem.finish(lindver);
        if (finishedMode == ATTACK_SHADOW_TRAP)
            LindverShadowTrapSystem.finish(lindver);
        if (finishedMode == ATTACK_CLAW_FRENZY)
            LindverClawFrenzySystem.finish(lindver);
        if (finishedMode == ATTACK_DIVE_SLAM)
            LindverDiveSlamSystem.finish(lindver);
        if (finishedMode == ATTACK_FALLING_SWORD
                && lindver.level() instanceof ServerLevel fallingLevel)
            LindverFallingSwordSystem.finish(fallingLevel, lindver);
        if (finishedMode == ATTACK_SWORD_STORM
                && lindver.level() instanceof ServerLevel swordLevel)
            LindverSwordStormSystem.finish(swordLevel, lindver);
        if (finishedMode == ATTACK_SHADOW_CHAIN
                && lindver.level() instanceof ServerLevel level) {
            LivingEntity victim = null;
            if (data.hasUUID(ATTACK_VICTIM_TAG)
                    && level.getEntity(data.getUUID(ATTACK_VICTIM_TAG)) instanceof LivingEntity found)
                victim = found;
            boolean completed = data.getDouble(ATTACK_TIME_TAG) >= LindverShadowChainSystem.FINISH_TICK;
            LindverShadowChainSystem.finish(level, lindver, completed ? victim : null);
        }
        if (finishedMode == ATTACK_AIR_SLASH || finishedMode == ATTACK_DRAGON_VOLLEY
                || finishedMode == ATTACK_SHADOW_CHAIN) {
            lindver.setEarlySkillPose(LindverEarlySkillRules.POSE_NONE);
            data.remove(EARLY_CAST_DEADLINE);
        }
        if (finishedMode == ATTACK_SHADOW_TRAP || finishedMode == ATTACK_HOMING_BARRAGE
                || finishedMode == ATTACK_IMPALE || finishedMode == ATTACK_AERIAL_ASSAULT) {
            lindver.setLateSkillPose(LindverLateSkillRules.NONE);
            data.remove(LATE_CAST_START); data.remove(LATE_CAST_DEADLINE);
            lindver.fallDistance = 0.0F;
        }
        if (finishedMode == ATTACK_SWORD_STORM || finishedMode == ATTACK_FALLING_SWORD
                || finishedMode == ATTACK_DIVE_SLAM || finishedMode == ATTACK_CLAW_FRENZY) {
            lindver.setMidSkillPose(LindverMidSkillRules.NONE);
            data.remove(MID_CAST_DEADLINE);
            lindver.fallDistance = 0.0F;
        }
        lindver.setCombatAnimationActive(false);
        data.remove(ATTACK_MODE_TAG);
        data.remove(ATTACK_TIME_TAG);
        data.remove(ATTACK_VICTIM_TAG);
        data.remove(ATTACK_FACING_TAG);
        data.remove(ATTACK_HIT_RAGE_TAG);
        data.remove(ATTACK_RECORDED_TAG);
        data.remove(AIR_AIM_X);
        data.remove(AIR_AIM_Y);
        data.remove(AIR_AIM_Z);
        data.remove(DRAGON_AIM_X);
        data.remove(DRAGON_AIM_Y);
        data.remove(DRAGON_AIM_Z);
        data.putDouble(RECOVERY_TARGET_TAG, GROUP_RECOVERY_TICKS);
        // Cooldown remains at zero until the next combat tick begins.
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
    }

    private static void applyWeakeningAura(ServerLevel level, LindverEntity lindver) {
        AABB area = new AABB(lindver.getX() - HALF_AURA, level.getMinBuildHeight(),
                lindver.getZ() - HALF_AURA, lindver.getX() + HALF_AURA,
                level.getMaxBuildHeight(), lindver.getZ() + HALF_AURA);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> LindverTacticalAI.isEnemy(level, lindver, entity))) {
            AltarEffects.apply(lindver, victim, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    45, 0, false, false, true));
            AltarEffects.apply(lindver, victim, new MobEffectInstance(MobEffects.DIG_SLOWDOWN,
                    45, 0, false, false, true));
            AltarEffects.apply(lindver, victim, new MobEffectInstance(MobEffects.WEAKNESS,
                    45, 0, false, false, true));
        }
    }

    // Called after the actual laser sample, including cancellation before the next AI tick.
    static void publishLaserFrame(LindverEntity body, int tick, boolean completed) {
        if (body.level().isClientSide || !body.isPhaseFourBoss()
                || !body.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)) return;
        ServerBossEvent bar = SOLO_BARS.get(body.getUUID());
        if (bar == null) return;
        UUID owner = body.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG);
        for (ServerPlayer viewer : bar.getPlayers())
            LindverHudPackets.send(viewer, bar, owner, body, tick, completed);
    }

    private static void updateSoloBossBar(ServerLevel level, LindverEntity lindver) {
        // The owner publishes the invocation HUD until the tick-140 handoff.
        if (lindver.isLinkedMaterializing()) {
            clearBossBars(lindver);
            return;
        }
        UUID id = lindver.getUUID();
        boolean phaseFourHud = lindver.isPhaseFourBoss()
                && lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG);
        ServerBossEvent bar = SOLO_BARS.computeIfAbsent(id,
                ignored -> new ServerBossEvent(Component.literal("Lindver"),
                        BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS));
        bar.setProgress(Mth.clamp(lindver.getHealth() / lindver.getMaxHealth(), 0.0F, 1.0F));
        Component title = phaseFourHud
                ? Component.translatable(LindverHudPackets.PHASE_FOUR_MARKER)
                : Component.literal("Lindver");
        bar.setName(title);
        ServerBossEvent shieldBar = SOLO_SHIELD_BARS.computeIfAbsent(id,
                ignored -> new ServerBossEvent(Component.literal("Lindver Armor"),
                        BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS));
        shieldBar.setVisible(!phaseFourHud && lindver.getBossMaxShield() > 0.0F);
        shieldBar.setName(Component.literal("Lindver Armor [" + Mth.ceil(lindver.getBossShield())
                + "/" + Mth.ceil(lindver.getBossMaxShield()) + "]"));
        shieldBar.setProgress(lindver.getBossMaxShield() > 0.0F
                ? lindver.getBossShield() / lindver.getBossMaxShield() : 0.0F);
        // Reconnecting and respawning can replace a ServerPlayer while keeping its UUID.
        // Remove the old subscription before attaching a fresh snapshot to the new one.
        for (ServerPlayer old : Set.copyOf(bar.getPlayers())) {
            if (old.level() != level || level.getServer().getPlayerList().getPlayer(old.getUUID()) != old) {
                if (phaseFourHud && !old.hasDisconnected()) LindverHudPackets.stop(old, bar);
                bar.removePlayer(old);
                shieldBar.removePlayer(old);
            }
        }
        long worldTick = level.getGameTime();
        float hudArmor = lindver.getBossShield(), hudMaximum = lindver.getBossMaxShield();
        int hudLaser = lindver.getUltimateLaserPhase();
        HudSent previous = SOLO_HUD_SENT.get(id);
        boolean hudChanged = phaseFourHud && (previous == null || previous.hp != bar.getProgress()
                || ShenronStage7SyncRules.lindverHudUpdate(worldTick, previous.at,
                        previous.armor, previous.maximum, previous.laser,
                        hudArmor, hudMaximum, hudLaser));
        boolean sentHud = false;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(lindver) <= 96.0D * 96.0D
                    && com.bich.shenron.world.altar.AltarEncounter.watching(lindver, player)) {
                boolean joined = !bar.getPlayers().contains(player);
                if (joined) {
                    bar.addPlayer(player);
                    shieldBar.addPlayer(player);
                }
                if (phaseFourHud && (joined || hudChanged)) {
                    int age = hudLaser == 0 ? 0 : Math.clamp(
                            com.bich.shenron.temporal.TemporalEntityTime.time(lindver)
                                    - lindver.getUltimateLaserStart(), 0, LindverUltimateLaserRules.TOTAL_TICKS - 1);
                    LindverHudPackets.send(player, bar, lindver.getPersistentData().getUUID(
                            ShenronPhase4Controller.OWNER_TAG), lindver, age, false);
                    sentHud = true;
                }
            } else if (bar.getPlayers().contains(player)) {
                if (phaseFourHud) LindverHudPackets.stop(player, bar);
                bar.removePlayer(player);
                shieldBar.removePlayer(player);
            }
        }
        if (phaseFourHud && sentHud && hudChanged)
            SOLO_HUD_SENT.put(id,new HudSent(worldTick,hudArmor,hudMaximum,hudLaser,bar.getProgress()));
        if (!phaseFourHud) SOLO_HUD_SENT.remove(id);
    }

    @SubscribeEvent
    public static void onRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)) return;
        LindverTacticalAI.clear(lindver);
        LindverAerialAssaultSystem.finish(lindver);
        LindverUltimateLaserSystem.finish(lindver);
        if (!isStandalone(lindver)) return;
        if (!event.getLevel().isClientSide()) clearBossBars(lindver);
    }

    private static void clearBossBars(LindverEntity lindver) {
        UUID id = lindver.getUUID();
        ServerBossEvent bar = SOLO_BARS.remove(id);
        SOLO_HUD_SENT.remove(id);
        if (bar != null) {
            for (ServerPlayer viewer : Set.copyOf(bar.getPlayers()))
                LindverHudPackets.stop(viewer, bar);
            bar.removeAllPlayers();
        }
        ServerBossEvent shieldBar = SOLO_SHIELD_BARS.remove(id);
        if (shieldBar != null) shieldBar.removeAllPlayers();
    }
}
