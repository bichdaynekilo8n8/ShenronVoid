package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Lindver Skill 5 (660 AI weight): rise and hover while eight real 3D blades
 * circle him; launch one sword every five virtual ticks toward the enemy's
 * position at release. Launched swords pierce enemies in a straight line.
 * Damage, hit-rate protection and cleanup are implemented by the server.
 */
public final class LindverSwordStormSystem {
    public static final int SELECTION_WEIGHT = 660;
    public static final double FINISH_TICK = 104.0D;
    private static final int SWORD_COUNT = 8;
    private static final double RISE_TICKS = 24.0D;
    private static final double RISE_HEIGHT = 3.1D;
    private static final double FIRST_SHOT_TICK = 45.0D;
    private static final double SHOT_SPACING = 5.0D;
    private static final double ORBIT_RADIUS = 2.15D;
    private static final String OWNED_SWORDS = "ShenronVoidLindverSwordStormOwnedUUIDs";
    private static final String ACTIVE = "ShenronVoidLindverSwordStormActive";
    private static final String SWORD_IDS = "ShenronVoidLindverSwordStormIds";
    private static final String BASE_Y = "ShenronVoidLindverSwordStormBaseY";
    private static final String OLD_GRAVITY = "ShenronVoidLindverSwordStormOldNoGravity";
    private static final String CAST = "ShenronVoidLindverSwordStormCast";
    private static final String REWARDED = "ShenronVoidLindverSwordStormRewarded";
    private static final DustParticleOptions MAGIC = new DustParticleOptions(
            new Vector3f(0.72F, 0.25F, 1.0F), 1.2F);
    private static final DustParticleOptions HALO = new DustParticleOptions(
            new Vector3f(0.93F, 0.81F, 1.0F), 0.9F);

    private LindverSwordStormSystem() { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 5)
                || !LindverTacticalAI.isEnemy(level, caster, target) || isActive(caster)
                || caster.distanceToSqr(target) > 36.0D * 36.0D
                || !caster.hasLineOfSight(target)) return 0;
        Vec3 ceilingTest = caster.position().add(0.0D, RISE_HEIGHT, 0.0D);
        if (ceilingTest.y >= level.getMaxBuildHeight() - 3
                || !level.hasChunkAt(BlockPos.containing(ceilingTest))) return 0;
        AABB raisedBox = caster.getBoundingBox().expandTowards(0.0D, RISE_HEIGHT, 0.0D);
        return LindverMidSkillSupport.loaded(level, raisedBox) && level.noCollision(caster, raisedBox)
                ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) == 0) return false;
        CompoundTag data = caster.getPersistentData();
        ListTag owned = new ListTag();
        for (Tag tag : data.getList(OWNED_SWORDS, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            if (entry.hasUUID("Id") && level.getEntity(entry.getUUID("Id")) instanceof LindverMagicSwordEntity sword
                    && sword.isOwnedBy(caster)) owned.add(entry);
        }
        int cast = data.getInt(CAST) + 1;
        int[] ids = new int[SWORD_COUNT];
        for (int i = 0; i < SWORD_COUNT; i++) {
            LindverMagicSwordEntity sword = LindverMagicSwordEntity.summon(
                    level, caster, i, cast);
            if (sword == null) {
                for (int j = 0; j < i; j++) {
                    Entity added = level.getEntity(ids[j]);
                    if (added instanceof LindverMagicSwordEntity) added.discard();
                }
                return false;
            }
            ids[i] = sword.getId();
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", sword.getUUID());
            owned.add(entry);
        }
        data.put(OWNED_SWORDS, owned);
        data.putInt(CAST, cast);
        data.putIntArray(SWORD_IDS, ids);
        data.putDouble(BASE_Y, caster.getY());
        data.putBoolean(OLD_GRAVITY, caster.isNoGravity());
        data.putBoolean(ACTIVE, true);
        caster.getNavigation().stop();
        caster.setNoGravity(true);
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(true);
        caster.setMidSkillPose(LindverMidSkillRules.STORM_RISE);
        LindverRageSystem.onSkillCast(caster);
        if (!caster.isPhaseFiveShadow()) level.sendParticles(MAGIC, caster.getX(), caster.getY() + 1.9D, caster.getZ(),
                64, 1.6D, 1.25D, 1.6D, 0.035D);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.4F, 0.73F);
        return true;
    }

    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        if (!LindverMidSkillSupport.validCaster(level, caster, target)) { finish(level, caster); return; }
        caster.setMidSkillPose(elapsed < RISE_TICKS
                ? LindverMidSkillRules.STORM_RISE : LindverMidSkillRules.STORM_HOVER);
        CompoundTag data = caster.getPersistentData();
        int[] ids = data.getIntArray(SWORD_IDS);
        int cast = data.getInt(CAST);
        if (ids.length != SWORD_COUNT) {
            finish(level, caster);
            return;
        }

        // Ascend only into collision-free volume. Hover in place during launch.
        double fraction = Mth.clamp(elapsed / RISE_TICKS, 0.0D, 1.0D);
        double wantedY = data.getDouble(BASE_Y)
                + RISE_HEIGHT * fraction * fraction * (3.0D - 2.0D * fraction);
        double dy = wantedY - caster.getY();
        if (dy > 0.001D) {
            if (!LindverMidSkillSupport.move(level, caster,
                    new Vec3(caster.getX(), wantedY, caster.getZ()))) {
                finish(level, caster);
                return;
            }
        }
        caster.setNoGravity(true);
        caster.setOnGround(false);
        caster.fallDistance = 0.0F;
        caster.setDeltaMovement(Vec3.ZERO);
        caster.getNavigation().stop();

        int available = 0;
        double angleBase = elapsed * 0.21D;
        for (int i = 0; i < SWORD_COUNT; i++) {
            Entity entity = level.getEntity(ids[i]);
            if (!(entity instanceof LindverMagicSwordEntity sword) || sword.isRemoved()
                    || !sword.isOwnedBy(caster, cast))
                continue;
            available++;
            if (!sword.isLaunched()) {
                double angle = angleBase + 2.0D * Math.PI * i / SWORD_COUNT;
                Vec3 center = caster.position().add(0.0D, 1.55D, 0.0D);
                Vec3 orbit = new Vec3(Math.cos(angle) * ORBIT_RADIUS,
                        Math.sin(angle * 2.0D) * 0.28D,
                        Math.sin(angle) * ORBIT_RADIUS);
                Vec3 destination = center.add(orbit);
                // Avoid showing an orbiting sword on the far side of a wall.
                // Only block collision matters for these harmless, non-colliding orbit visuals.
                if (!LindverMidSkillSupport.blocksClear(level, new AABB(destination, destination).inflate(0.25D))) {
                    destination = center.add(orbit.scale(0.35D));
                    if (!LindverMidSkillSupport.blocksClear(level, new AABB(destination, destination).inflate(0.25D))) {
                        sword.discard();
                        continue;
                    }
                }
                sword.orbitAt(destination,
                        new Vec3(-Math.sin(angle), 0.14D, Math.cos(angle)));
            }
        }
        if (available == 0) {
            finish(level, caster);
            return;
        }

        if (caster.tickCount % 5 == 0) {
            Vec3 center = caster.position().add(0.0D, 1.5D, 0.0D);
            if (!caster.isPhaseFiveShadow()) level.sendParticles(MAGIC, center.x, center.y, center.z,
                    5, 1.7D, 0.62D, 1.7D, 0.015D);
            if (!caster.isPhaseFiveShadow()) level.sendParticles(HALO, center.x, center.y, center.z,
                    3, 1.5D, 0.55D, 1.5D, 0.009D);
            if (elapsed < FIRST_SHOT_TICK)
                if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.ENCHANT, center.x, center.y, center.z,
                        4, 1.6D, 0.65D, 1.6D, 0.02D);
        }

        // Every blade locks its own firing vector at its release tick.
        // Neither launched swords nor completed casts pursue a dodging target.
        for (int i = 0; i < SWORD_COUNT; i++) {
            double shootAt = FIRST_SHOT_TICK + SHOT_SPACING * i;
            if (previous >= shootAt || elapsed < shootAt) continue;
            Entity entity = level.getEntity(ids[i]);
            if (!(entity instanceof LindverMagicSwordEntity sword) || sword.isRemoved()
                    || !sword.isOwnedBy(caster, cast))
                continue;
            Vec3 future = target.getBoundingBox().getCenter()
                    .add(target.getDeltaMovement().scale(2.0D));
            if(LindverTacticalAI.adaptive(caster))future=target.getBoundingBox().getCenter().add(LindverTacticalAI.boundedLead(target,2));
            Vec3 direction = future.subtract(sword.position());
            if (sword.launch(direction)) {
                ArenaResonance.impact(caster, ArenaResonanceProfile.LINDVER_SWORD_STORM, sword.position());
                LindverCombatController.recordNativeRelease(caster,5);
                if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.END_ROD,
                        sword.getX(), sword.getY(), sword.getZ(),
                        5, 0.25D, 0.25D, 0.25D, 0.07D);
                level.playSound(null, sword.getX(), sword.getY(), sword.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE,
                        1.05F, 0.77F + i * 0.065F);
            }
        }
    }

    /** A cast awards +8 Rage only once, after any of its eight swords hits. */
    public static void onSwordHit(LindverEntity caster, int cast) {
        if (caster == null || !caster.isAlive()) return;
        CompoundTag data = caster.getPersistentData();
        if (cast > 0 && data.getInt(CAST) == cast && data.getInt(REWARDED) != cast) {
            data.putInt(REWARDED, cast);
            LindverRageSystem.onSkillHit(caster);
        }
    }

    /** Restore ordinary gravity and remove unlaunched visual swords safely. */
    public static void finish(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        for (int id : data.getIntArray(SWORD_IDS)) {
            Entity entity = level.getEntity(id);
            if (entity instanceof LindverMagicSwordEntity sword
                    && sword.isOwnedBy(caster, data.getInt(CAST)) && !sword.isLaunched())
                sword.discard();
        }
        caster.setNoGravity(false);
        caster.fallDistance = 0.0F;
        caster.setMidSkillPose(LindverMidSkillRules.NONE);
        caster.setDeltaMovement(Vec3.ZERO);
        data.remove(ACTIVE);
        data.remove(SWORD_IDS);
        data.remove(BASE_Y);
        data.remove(OLD_GRAVITY);
    }

    /** Unload/death also retire launched swords; ordinary completion lets finite flights finish. */
    public static void cancel(ServerLevel level, LindverEntity caster) {
        for (Tag tag : caster.getPersistentData().getList(OWNED_SWORDS, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            if (entry.hasUUID("Id") && level.getEntity(entry.getUUID("Id")) instanceof LindverMagicSwordEntity sword
                    && sword.isOwnedBy(caster)) sword.discard();
        }
        caster.getPersistentData().remove(OWNED_SWORDS);
        finish(level, caster);
    }

}
