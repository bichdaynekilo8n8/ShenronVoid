package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Skill 21. A separate one-shot lease; skills 19 and 20 retain their own lifecycles. */
public final class ShenronPhase5LindverUltimateShadow {
    private static final String ACTIVE = "ShenronVoidP5UltimateShadowActive";
    private static final String UNTIL = "ShenronVoidP5UltimateShadowUntil";
    private static final String STARTED = "ShenronVoidP5UltimateShadowStarted";
    private static final String BORN = "ShenronVoidP5UltimateShadowBorn";
    private static final String WORLD_BORN = "ShenronVoidP5UltimateShadowWorldBorn";
    private static final String RAGE_RELEASED = "ShenronRageLindverReleased";
    private static final int MAX_WORLD_LIFETIME = LindverUltimateLaserRules.TOTAL_TICKS * 4;
    private ShenronPhase5LindverUltimateShadow() { }

    private static boolean validOwner(ShenronBossEntity owner) {
        return owner.isAlive() && !owner.isRemoved() && owner.canUseFullPhase5Skills()
                && !owner.isAwakening() && !owner.isDeathCharging()
                && !owner.isDeathCinematic() && !owner.isDeathLanding();
    }

    public static boolean canSummon(ShenronBossEntity owner) {
        if (com.bich.shenron.command.ForceSkillTest.active(owner)) return true;
        if (owner.isFinalRage() && (releasedInRage(owner) || !RealityRules.rageLindverWindow(owner.getFinalRageTicks()))) return false;
        if (!(owner.level() instanceof ServerLevel level) || !validOwner(owner)) return false;
        CompoundTag data = owner.getPersistentData();
        if (!data.hasUUID(ACTIVE)) return true;
        Entity previous = level.getEntity(data.getUUID(ACTIVE));
        if (previous instanceof LindverEntity shade && shade.isAlive()
                && shade.isPhaseFiveUltimateShadow()
                && ShenronPhase5LindverShadow.belongsTo(shade, owner)) return false;
        return previous != null || level.getGameTime() >= data.getLong(UNTIL);
    }

    public static boolean releasedInRage(ShenronBossEntity owner) { return owner.getPersistentData().getBoolean(RAGE_RELEASED); }

    public static boolean keepsRageTime(Entity entity) {
        return entity instanceof LindverEntity shade && shade.isPhaseFiveUltimateShadow()
                && entity.level() instanceof ServerLevel level && owner(level, shade) instanceof ShenronBossEntity boss
                && boss.isFinalRage();
    }

    private static ShenronBossEntity owner(ServerLevel level, LindverEntity shade) {
        CompoundTag data = shade.getPersistentData();
        if (!shade.isPhaseFiveUltimateShadow() || !data.hasUUID(ShenronPhase5LindverShadow.OWNER)) return null;
        Entity entity = level.getEntity(data.getUUID(ShenronPhase5LindverShadow.OWNER));
        return entity instanceof ShenronBossEntity boss && boss.level() == level && validOwner(boss) ? boss : null;
    }

    public static boolean mayDamage(ServerLevel level, LindverEntity shade, LivingEntity target) {
        ShenronBossEntity owner = owner(level, shade);
        return owner != null && target != null && !(target instanceof LindverEntity)
                && !(target instanceof ShenronBossEntity)
                && owner.isValidCombatTarget(target) && !shade.isAlliedTo(target);
    }

    static boolean canBegin(ServerLevel level, LindverEntity shade, LivingEntity target) {
        ShenronBossEntity owner = owner(level, shade);
        CompoundTag data = shade.getPersistentData();
        return owner != null && !data.getBoolean(STARTED) && data.hasUUID(ShenronPhase5LindverShadow.VICTIM)
                && target != null && data.getUUID(ShenronPhase5LindverShadow.VICTIM).equals(target.getUUID())
                && owner.getPersistentData().hasUUID(ACTIVE)
                && owner.getPersistentData().getUUID(ACTIVE).equals(shade.getUUID());
    }

    static void markStarted(LindverEntity shade) { shade.getPersistentData().putBoolean(STARTED, true); }

    public static boolean summon(ServerLevel level, ShenronBossEntity boss, LivingEntity target) {
        if (boss.level() != level || !canSummon(boss) || !boss.isValidCombatTarget(target)) return false;
        LindverEntity shade = ModEntities.LINDVER.get().create(level);
        if (shade == null) return false;
        AltarEncounter.inherit(boss, shade);
        LindverCombatController.configureStandalone(shade);
        shade.setPhaseFiveShadow(true);
        shade.setPhaseFiveUltimateShadow(true);
        shade.markPhantomAppearance();
        shade.setCustomNameVisible(false);
        CompoundTag data = shade.getPersistentData();
        data.putUUID(ShenronPhase5LindverShadow.OWNER, boss.getUUID());
        data.putUUID(ShenronPhase5LindverShadow.VICTIM, target.getUUID());
        data.putLong(BORN, com.bich.shenron.temporal.TemporalEntityTime.time(shade));
        data.putLong(WORLD_BORN, level.getGameTime());
        // Resolve a safe floor BEFORE adding the entity: no live teleport or pursuit is performed.
        boolean placed = false;
        for (double radius : new double[]{6.0D, 8.0D, 10.0D}) {
            for (int angle = 0; angle < 8 && !placed; angle++) {
                double radians = angle * Math.PI / 4;
                for (int offset = 2; offset >= -3 && !placed; offset--) {
                    Vec3 feet = new Vec3(target.getX() + radius * Math.cos(radians),
                            Math.floor(target.getY()) + offset, target.getZ() + radius * Math.sin(radians));
                    if (!LindverTacticalAI.canStandAt(level, shade, feet)) continue;
                    shade.moveTo(feet.x, feet.y, feet.z, boss.getYRot(), 0);
                    placed = shade.hasLineOfSight(target);
                }
            }
            if (placed) break;
        }
        if (!placed) return false;
        // Face the victim before the shared channel samples the caster's look.
        // Tracking/turn limits and the tick-90 lock then belong entirely to the native laser.
        Vec3 initialAim = target.getBoundingBox().getCenter().subtract(LindverUltimateLaserSystem.origin(shade));
        float yaw = (float) Math.toDegrees(Math.atan2(-initialAim.x, initialAim.z));
        shade.setYRot(yaw); shade.setYBodyRot(yaw); shade.setYHeadRot(yaw);
        shade.setXRot((float) -Math.toDegrees(Math.atan2(initialAim.y, initialAim.horizontalDistance())));
        shade.setTarget(target);
        shade.setOnGround(true);
        shade.setNoGravity(true);
        shade.getNavigation().stop();
        shade.setDeltaMovement(Vec3.ZERO);
        if (!level.addFreshEntity(shade)) return false;
        CompoundTag state = boss.getPersistentData();
        state.putUUID(ACTIVE, shade.getUUID());
        state.putLong(UNTIL, level.getGameTime() + MAX_WORLD_LIFETIME + 20);
        if (!LindverRageSystem.chargeInheritedUltimate(shade)
                || !LindverCombatController.startShadowUltimate(level, shade, target)) {
            dissolve(level, shade);
            return false;
        }
        ArenaResonance.impact(boss, ArenaResonanceProfile.LINDVER_SHADOW_ULTIMATE, shade.position());
        if (boss.isFinalRage()) state.putBoolean(RAGE_RELEASED, true);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, shade.getX(), shade.getY() + 1, shade.getZ(),
                32, .65D, 1.0D, .65D, .04D);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, shade.getX(), shade.getY() + 1, shade.getZ(),
                36, .7D, 1.0D, .7D, .06D);
        return true;
    }

    /** This gate runs before ordinary AI; never allow a fallback cast, retarget or pursuit. */
    public static boolean tick(ServerLevel level, LindverEntity shade) {
        ShenronBossEntity boss = owner(level, shade);
        CompoundTag data = shade.getPersistentData();
        if (!data.contains(WORLD_BORN)) data.putLong(WORLD_BORN, level.getGameTime());
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(shade) - data.getLong(BORN);
        if (boss == null || !boss.getPersistentData().hasUUID(ACTIVE)
                || !boss.getPersistentData().getUUID(ACTIVE).equals(shade.getUUID())
                || !data.getBoolean(STARTED) || age < 0 || age >= LindverUltimateLaserRules.TOTAL_TICKS
                || ShenronShadowRules.leaseExpired(level.getGameTime(), data.getLong(WORLD_BORN), MAX_WORLD_LIFETIME)
                || shade.isPassenger() || !LindverUltimateLaserSystem.isActive(shade)
                || LindverCombatController.getCurrentSkillId(shade) != 14) {
            dissolve(level, shade);
            return false;
        }
        shade.getNavigation().stop();
        shade.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    public static void releaseOwner(ServerLevel level, LindverEntity shade) {
        CompoundTag data = shade.getPersistentData();
        if (data.hasUUID(ShenronPhase5LindverShadow.OWNER)
                && level.getEntity(data.getUUID(ShenronPhase5LindverShadow.OWNER)) instanceof ShenronBossEntity boss) {
            CompoundTag state = boss.getPersistentData();
            if (state.hasUUID(ACTIVE) && state.getUUID(ACTIVE).equals(shade.getUUID())) {
                state.remove(ACTIVE);
                state.remove(UNTIL);
            }
        }
    }

    public static void dissolve(ServerLevel level, LindverEntity shade) {
        releaseOwner(level, shade);
        // Reuse skill 19's dark smoke/sound and complete child/channel cleanup.
        ShenronPhase5LindverShadow.dissolve(level, shade);
    }
}
