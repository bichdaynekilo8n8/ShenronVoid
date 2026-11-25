package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.UUID;

/** Phase-5 skill 19: one real Lindver combatant, one committed offensive skill. */
public final class ShenronPhase5LindverShadow {
    public static final String OWNER = "ShenronVoidP5ShadowOwner";
    public static final String VICTIM = "ShenronVoidP5ShadowVictim";
    private static final String SELECTED = "ShenronVoidP5ShadowSkill";
    private static final String STARTED = "ShenronVoidP5ShadowStarted";
    private static final String BORN = "ShenronVoidP5ShadowBorn";
    private static final String WORLD_BORN = "ShenronVoidP5ShadowWorldBorn";
    private static final String OWNER_ACTIVE = "ShenronVoidP5ShadowActive";
    private static final int MAX_LIFETIME = 980; // Skill 12 itself takes 800 world ticks.
    private static final int MAX_WORLD_LIFETIME = MAX_LIFETIME * 3;
    private static final DustParticleOptions PURPLE = new DustParticleOptions(
            new Vector3f(0.52F, 0.17F, 0.90F), 1.3F);
    private static final DustParticleOptions BLACK_SMOKE = new DustParticleOptions(
            new Vector3f(0.055F, 0.025F, 0.09F), 1.6F);
    // The shade borrows one native attack, never a child-summoning lineage.


    private ShenronPhase5LindverShadow() { }

    public static boolean isShadow(LindverEntity entity) {
        return entity != null && entity.isPhaseFiveShadow();
    }

    public static boolean isLockedVictim(LindverEntity shadow, LivingEntity other) {
        CompoundTag data = shadow.getPersistentData();
        return other != null && data.hasUUID(VICTIM)
                && data.getUUID(VICTIM).equals(other.getUUID());
    }

    /** Shared command path cannot force the shade into a second or forbidden cast. */
    public static boolean mayBeginSelectedSkill(LindverEntity shade, int skill) {
        if (com.bich.shenron.command.ForceSkillTest.active(shade)) return true;
        if (!shade.isPhaseFiveShadow()) return true;
        CompoundTag data = shade.getPersistentData();
        return ShenronShadowRules.isLindverAttack(skill)
                && !data.getBoolean(STARTED) && data.getInt(SELECTED) == skill
                && data.hasUUID(OWNER) && data.hasUUID(VICTIM);
    }

    public static boolean belongsTo(LindverEntity shadow, ShenronBossEntity owner) {
        CompoundTag data = shadow.getPersistentData();
        return shadow.isPhaseFiveShadow() && data.hasUUID(OWNER)
                && data.getUUID(OWNER).equals(owner.getUUID());
    }

    public static boolean canSummon(ShenronBossEntity owner) {
        if (com.bich.shenron.command.ForceSkillTest.active(owner)) return true;
        if (!(owner.level() instanceof ServerLevel level) || !owner.isAlive() || owner.isRemoved()
                || !owner.canUseFullPhase5Skills() || owner.isAwakening() || owner.isDeathCharging()
                || owner.isDeathCinematic() || owner.isDeathLanding()) return false;
        CompoundTag state = owner.getPersistentData();
        if (!state.hasUUID(OWNER_ACTIVE)) return true;
        Entity previous = level.getEntity(state.getUUID(OWNER_ACTIVE));
        if (previous instanceof LindverEntity living && living.isAlive()
                && belongsTo(living, owner)) return false;
        return previous != null || level.getGameTime()
                >= state.getLong("ShenronVoidP5ShadowActiveUntil");
    }

    public static boolean summon(ServerLevel level, ShenronBossEntity owner, LivingEntity target) {
        if (!owner.isAlive() || !owner.canUseFullPhase5Skills() || owner.isAwakening()
                || !owner.isValidCombatTarget(target)
                || !canSummon(owner)) return false;
        CompoundTag state = owner.getPersistentData();
        if (state.hasUUID(OWNER_ACTIVE)) {
            Entity existing = level.getEntity(state.getUUID(OWNER_ACTIVE));
            if (existing instanceof LindverEntity shade && shade.isAlive()
                    && belongsTo(shade, owner)) return false;
            // A previously tracked shadow in an unloaded chunk is not replaced.
            if (existing == null
                    && state.getLong("ShenronVoidP5ShadowActiveUntil") > level.getGameTime()) return false;
            state.remove(OWNER_ACTIVE);
        }

        LindverEntity shade = ModEntities.LINDVER.get().create(level);
        if (shade == null) return false;
        shade.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), 0.0F);
        // Shared combat attributes / attack pipeline, but no HP synchronization or Phase-4 owner.
        LindverCombatController.configureStandalone(shade);
        shade.setPhaseFiveShadow(true);
        shade.setCustomNameVisible(false);
        shade.setPersistenceRequired();
        shade.getPersistentData().putUUID(OWNER, owner.getUUID());
        shade.getPersistentData().putUUID(VICTIM, target.getUUID());
        shade.getPersistentData().putLong(BORN, com.bich.shenron.temporal.TemporalEntityTime.time(shade));
        shade.getPersistentData().putLong(WORLD_BORN, level.getGameTime());
        shade.getPersistentData().putBoolean(STARTED, false);
        // Reuse Lindver's collision-checked target-relative teleport formation.
        if (!LindverTacticalAI.blinkNear(level, shade, target, true)) return false;
        // blinkNear has already verified a solid floor. Without this flag,
        // ground-only skills were excluded before the first physics tick.
        shade.setOnGround(true);
        shade.setTarget(target);
        // Native Lindver AI exposes situational selection weights. Honor them
        // instead of choosing all 12 attacks with equal probability.
        int[] weights = new int[12];
        int totalWeight = 0;
        for (int skill = 2; skill <= 13; skill++) {
            if (!ShenronShadowRules.isLindverAttack(skill)) continue;
            weights[skill - 2] = Math.max(0, Math.min(10_000,
                    selectionWeight(level, shade, target, skill)));
            totalWeight += weights[skill - 2];
        }
        if (totalWeight <= 0) return false;
        int selected = 2 + ShenronShadowRules.weightedIndex(weights,
                owner.getRandom().nextInt(totalWeight));
        if (!ShenronShadowRules.isLindverAttack(selected)) return false;
        shade.getPersistentData().putInt(SELECTED, selected);
        if (!level.addFreshEntity(AltarEncounter.inherit(owner, shade))) return false;
        ArenaResonance.impact(owner, ArenaResonanceProfile.LINDVER_SHADOW, shade.position());
        state.putUUID(OWNER_ACTIVE, shade.getUUID());
        state.putLong("ShenronVoidP5ShadowActiveUntil", level.getGameTime() + MAX_WORLD_LIFETIME + 20);
        emit(level, shade.position().add(0, 1.0D, 0), true);
        level.playSound(null, shade.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.HOSTILE, 1.0F, 0.55F);
        return true;
    }

    private static int selectionWeight(ServerLevel level, LindverEntity shade, LivingEntity target, int skill) {
        return switch (skill) {
            case 2 -> LindverAirSlashSystem.selectionWeight(level, shade, target);
            case 3 -> LindverDragonVolleySystem.selectionWeight(level, shade, target);
            case 4 -> LindverShadowChainSystem.selectionWeight(level, shade, target);
            case 5 -> LindverSwordStormSystem.selectionWeight(level, shade, target);
            case 6 -> LindverFallingSwordSystem.selectionWeight(level, shade, target);
            case 7 -> LindverDiveSlamSystem.selectionWeight(level, shade, target);
            case 8 -> LindverClawFrenzySystem.selectionWeight(level, shade, target);
            case 9 -> LindverShadowTrapSystem.selectionWeight(level, shade, target);
            case 10 -> LindverHomingBarrageSystem.selectionWeight(level, shade, target);
            case 11 -> LindverImpaleSystem.selectionWeight(level, shade, target);
            case 12 -> LindverAerialAssaultSystem.selectionWeight(level, shade, target);
            case 13 -> LindverEnderDragonShadowSystem.selectionWeight(level, shade, target);
            default -> 0;
        };
    }

    /** Called before the regular Lindver AI. False means do not run ordinary combat AI. */
    public static boolean tick(ServerLevel level, LindverEntity shade) {
        CompoundTag data = shade.getPersistentData();
        if (!data.contains(WORLD_BORN)) data.putLong(WORLD_BORN, level.getGameTime());
        if (!data.hasUUID(OWNER) || !data.hasUUID(VICTIM)) {
            dissolve(level, shade);
            return false;
        }
        Entity foundOwner = level.getEntity(data.getUUID(OWNER));
        if (!(foundOwner instanceof ShenronBossEntity owner) || !owner.isAlive()
                || owner.isRemoved() || !owner.canUseFullPhase5Skills() || owner.isAwakening()
                || owner.isDeathCharging() || owner.isDeathCinematic() || owner.isDeathLanding()
                || !owner.getPersistentData().hasUUID(OWNER_ACTIVE)
                || !owner.getPersistentData().getUUID(OWNER_ACTIVE).equals(shade.getUUID())
                || ShenronShadowRules.leaseExpired(level.getGameTime(), data.getLong(WORLD_BORN), MAX_WORLD_LIFETIME)
                || ShenronShadowRules.leaseExpired(
                        com.bich.shenron.temporal.TemporalEntityTime.time(shade),
                        data.getLong(BORN), MAX_LIFETIME + 1L)) {
            dissolve(level, shade);
            return false;
        }
        Entity foundTarget = level.getEntity(data.getUUID(VICTIM));
        if (!(foundTarget instanceof LivingEntity target) || !owner.isValidCombatTarget(target)
                || !LindverTacticalAI.isEnemy(level, shade, target)) {
            dissolve(level, shade);
            return false;
        }
        if (data.getBoolean(STARTED)) {
            if (!LindverCombatController.hasActiveAttack(shade)) {
                shade.getNavigation().stop();
                shade.setDeltaMovement(Vec3.ZERO);
                // Native casts may finish before their projectiles/clouds/trap.
                // Use real effect state, not an arbitrary grace period that cuts
                // short Dragon Volley's 100-tick breath clouds.
                if (!hasPendingEffects(level, shade, data.getInt(SELECTED))) dissolve(level, shade);
                return false;
            }
            // Never allow native target selection to replace the owner's locked victim.
            shade.setTarget(target);
            return true;
        }
        shade.setTarget(target);
        int skill = data.getInt(SELECTED);
        if (com.bich.shenron.temporal.TemporalEntityTime.time(shade) - data.getLong(BORN) > 100) {
            dissolve(level, shade);
            return false;
        }
        if (shade.tickCount % 5 == 0 &&
                LindverCombatController.forceSkillForCommand(level, shade, target, skill)) {
            data.putBoolean(STARTED, true);
            return true;
        }
        // One selected skill only: approach and retry THAT skill, never reroll.
        LindverTacticalAI.pursue(level, shade, target);
        return false;
    }

    private static boolean hasPendingEffects(ServerLevel level, LindverEntity shade, int skill) {
        return switch (skill) {
            case 2 -> LindverAirSlashSystem.hasPendingEffects(shade);
            case 3 -> LindverDragonVolleySystem.hasPendingEffects(shade);
            case 4 -> LindverShadowChainSystem.hasPendingEffects(shade);
            case 5 -> !level.getEntitiesOfClass(com.bich.shenron.entity.LindverMagicSwordEntity.class,
                    shade.getBoundingBox().inflate(96), sword -> !sword.isRemoved() && sword.isOwnedBy(shade)).isEmpty();
            case 9 -> LindverShadowTrapSystem.hasPendingTrap(level, shade);
            case 10 -> !level.getEntitiesOfClass(com.bich.shenron.entity.LindverHomingOrbEntity.class,
                    shade.getBoundingBox().inflate(96), orb -> !orb.isRemoved() && orb.isOwnedBy(shade)).isEmpty();
            default -> false;
        };
    }

    public static void dissolve(ServerLevel level, LindverEntity shade) {
        if (shade.isRemoved()) return;
        CompoundTag data = shade.getPersistentData();
        if (data.hasUUID(OWNER)
                && level.getEntity(data.getUUID(OWNER)) instanceof ShenronBossEntity owner) {
            CompoundTag state = owner.getPersistentData();
            if (state.hasUUID(OWNER_ACTIVE)
                    && state.getUUID(OWNER_ACTIVE).equals(shade.getUUID())) {
                state.remove(OWNER_ACTIVE);
                state.remove("ShenronVoidP5ShadowActiveUntil");
            }
        }
        LindverCombatController.suspendLinkedBody(level, shade);
        emit(level, shade.position().add(0, 1.0D, 0), false);
        level.playSound(null, shade.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.HOSTILE, 0.75F, 0.65F);
        shade.discard();
    }

    private static void emit(ServerLevel level, Vec3 at, boolean appear) {
        level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z,
                appear ? 28 : 65, 0.65D, 1.0D, 0.65D, 0.04D);
        level.sendParticles(BLACK_SMOKE, at.x, at.y, at.z,
                appear ? 18 : 45, 0.75D, 1.05D, 0.75D, 0.02D);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z,
                appear ? 32 : 45, 0.7D, 1.0D, 0.7D, 0.08D);
        level.sendParticles(PURPLE, at.x, at.y, at.z,
                appear ? 20 : 40, 0.7D, 0.85D, 0.7D, 0.025D);
    }
}
