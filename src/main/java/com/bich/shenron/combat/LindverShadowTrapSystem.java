package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverShadeEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Skill 9, AI weight 900: an evasive, collision-checked backward dash that
 * leaves behind a real Lindver-shaped trap for exactly 120 world ticks.
 * Contact or six-second timeout detonates it ONCE for 8 attributed Void
 * damage, 60 ticks of stun and four amplifier-9 (level X) debuffs.
 */
public final class LindverShadowTrapSystem {
    public static final int SELECTION_WEIGHT = 900;
    public static final double FINISH_TICK = 12.0D;
    public static final int TRAP_DURATION_TICKS = 120;

    private static final double DASH_TICKS = 7.0D;
    private static final double TRIGGER_RADIUS = 1.05D;
    private static final double BLAST_RADIUS = 3.0D;
    private static final int EFFECT_TICKS = 60;
    private static final int EFFECT_AMPLIFIER = 9; // display level 10
    private static final String TRAP_UUID = "ShenronVoidLindverShadowTrapUUID";
    private static final String ACTIVE = "ShenronVoidLindverShadowTrapCasting";
    private static final String CAST = "ShenronVoidLindverShadowTrapCast";
    private static final String HIT_CAST = "ShenronVoidLindverShadowTrapHitCast";
    private static final String LAST_TRAP_ID = "ShenronVoidLindverShadowTrapId";
    private static final String FROM_X = "ShenronVoidLindverShadowTrapFromX";
    private static final String FROM_Y = "ShenronVoidLindverShadowTrapFromY";
    private static final String FROM_Z = "ShenronVoidLindverShadowTrapFromZ";
    private static final String TO_X = "ShenronVoidLindverShadowTrapToX";
    private static final String TO_Y = "ShenronVoidLindverShadowTrapToY";
    private static final String TO_Z = "ShenronVoidLindverShadowTrapToZ";

    private static final DustParticleOptions DARK_VIOLET = new DustParticleOptions(
            new Vector3f(0.30F, 0.08F, 0.55F), 1.45F);
    private static final DustParticleOptions LILAC = new DustParticleOptions(
            new Vector3f(0.82F, 0.61F, 1.0F), 1.1F);
    private static final DustParticleOptions WARNING = new DustParticleOptions(
            new Vector3f(0.96F, 0.17F, 0.33F), 1.25F);

    private LindverShadowTrapSystem() { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginLateSkill(level, caster, 9)
                || !LindverTacticalAI.isEnemy(level, caster, target) || isActive(caster)
                || caster.distanceToSqr(target) > 13.0D * 13.0D
                || !caster.onGround()) return 0;
        // Only one untriggered shadow can remain active per Lindver.
        int trapId = caster.getPersistentData().getInt(LAST_TRAP_ID);
        if (level.getEntity(trapId) instanceof LindverShadeEntity shade
                && shade.isTrapOwnedBy(caster) && !shade.isRemoved()) return 0;
        return findDashDestination(level, caster, target) == null ? 0 : SELECTION_WEIGHT;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) == 0) return false;
        Vec3 from = caster.position();
        Vec3 to = findDashDestination(level, caster, target);
        if (to == null) return false;
        CompoundTag data = caster.getPersistentData();
        int cast = data.getInt(CAST) + 1;
        LindverShadeEntity shade = LindverShadeEntity.trap(level, caster, from, cast);
        if (shade == null) return false;

        data.putInt(CAST, cast);
        data.putInt(LAST_TRAP_ID, shade.getId());
        data.putUUID(TRAP_UUID, shade.getUUID());
        putPoint(data, from, FROM_X, FROM_Y, FROM_Z);
        putPoint(data, to, TO_X, TO_Y, TO_Z);
        data.putBoolean(ACTIVE, true);
        caster.getNavigation().stop();
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(true);
        caster.setNoGravity(true);
        caster.setLateSkillPose(LindverLateSkillRules.TRAP_STEP);
        ArenaResonance.instant(caster, ArenaResonanceProfile.LINDVER_SHADOW_TRAP, from);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, from.x, from.y, from.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2F, 0.7F);
        level.sendParticles(DARK_VIOLET, from.x, from.y + 1.1D, from.z,
                46, 0.65D, 0.85D, 0.65D, 0.08D);
        return true;
    }

    public static void advance(ServerLevel level, LindverEntity caster,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        CompoundTag data = caster.getPersistentData();
        Vec3 from = getPoint(data, FROM_X, FROM_Y, FROM_Z);
        Vec3 to = getPoint(data, TO_X, TO_Y, TO_Z);
        if (!finite(from) || !finite(to)) {
            finish(caster);
            return;
        }
        if (previous < DASH_TICKS) {
            double t = Mth.clamp(elapsed / DASH_TICKS, 0.0D, 1.0D);
            double smooth = t * t * (3.0D - 2.0D * t);
            if (!moveSafely(level, caster, from.lerp(to, smooth))) {
                // Even a newly obstructed dash may leave its already spawned
                // shadow behind; no through-wall motion or midcast teleport.
                finish(caster);
                return;
            }
        }
        if (elapsed >= DASH_TICKS) caster.setNoGravity(false);
        caster.fallDistance = 0.0F;
        caster.setDeltaMovement(Vec3.ZERO);
        if (caster.tickCount % 3 == 0 && elapsed < DASH_TICKS) {
            Vec3 center = caster.position().add(0.0D, 1.2D, 0.0D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    center.x, center.y, center.z, 20,
                    0.43D, 0.62D, 0.43D, 0.06D);
            level.sendParticles(LILAC, center.x, center.y, center.z,
                    12, 0.35D, 0.51D, 0.35D, 0.015D);
        }
    }

    /** Called by the trap visual once per world tick, never from the AI clock. */
    public static void tickTrap(ServerLevel level, LindverShadeEntity shade,
                                LindverEntity caster) {
        if (shade.isRemoved() || !shade.isTrap()) return;
        Vec3 center = shade.position();
        int age = (int)(com.bich.shenron.temporal.TemporalEntityTime.time(shade) - shade.getTrapBornTick());
        if (age < 0 || !caster.isAlive() || caster.isRemoved() || caster.level() != level
                || !LindverMidSkillSupport.loaded(level, shade.getBoundingBox().inflate(BLAST_RADIUS))) {
            shade.discard(); return;
        }
        if (age % 4 == 0) {
            level.sendParticles(DARK_VIOLET, center.x, center.y + 1.28D, center.z,
                    10, 0.45D, 0.92D, 0.45D, 0.02D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    center.x, center.y + 1.0D, center.z,
                    7, 0.42D, 0.85D, 0.42D, 0.013D);
        }
        if (age >= TRAP_DURATION_TICKS - 20 && age % 4 == 0)
            level.sendParticles(WARNING, center.x, center.y + 0.5D, center.z,
                    13, 0.85D, 0.23D, 0.85D, 0.02D);

        AABB touch = new AABB(center.x - TRIGGER_RADIUS, center.y - 0.2D,
                center.z - TRIGGER_RADIUS, center.x + TRIGGER_RADIUS,
                center.y + 2.85D, center.z + TRIGGER_RADIUS);
        boolean touched = !level.getEntitiesOfClass(LivingEntity.class, touch,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity)
                        && entity.getBoundingBox().intersects(touch)
                        && level.clip(new ClipContext(center.add(0, 1.1D, 0), entity.getBoundingBox().getCenter(),
                                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType() == HitResult.Type.MISS).isEmpty();
        if (touched || LindverLateSkillRules.trapExpired(com.bich.shenron.temporal.TemporalEntityTime.time(shade), shade.getTrapBornTick())) {
            // Discard before applying attributed damage: a death/mark event
            // cannot reenter this entity's tick and detonate a second time.
            shade.discard();
            detonate(level, caster, center, shade.getTrapCast());
        }
    }

    private static void detonate(ServerLevel level, LindverEntity caster,
                                 Vec3 center, int cast) {
        level.sendParticles(ParticleTypes.EXPLOSION,
                center.x, center.y + 1.0D, center.z,
                7, 0.95D, 0.68D, 0.95D, 0.04D);
        level.sendParticles(DARK_VIOLET, center.x, center.y + 1.0D, center.z,
                66, 1.45D, 1.15D, 1.45D, 0.1D);
        level.sendParticles(LILAC, center.x, center.y + 0.75D, center.z,
                49, 1.55D, 0.65D, 1.55D, 0.085D);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 1.45F, 0.73F);

        AABB area = new AABB(center.x - BLAST_RADIUS, center.y - 1.0D,
                center.z - BLAST_RADIUS, center.x + BLAST_RADIUS,
                center.y + 4.0D, center.z + BLAST_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
            Vec3 offset = target.getBoundingBox().getCenter()
                    .subtract(center.add(0.0D, 1.0D, 0.0D));
            if (offset.x * offset.x + offset.z * offset.z > BLAST_RADIUS * BLAST_RADIUS
                    || Math.abs(offset.y) > 2.65D) continue;
            if (level.clip(new ClipContext(center.add(0.0D, 1.1D, 0.0D),
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                    .getType() != HitResult.Type.MISS) continue;

            ShenronStunHandler.stun(caster, target, EFFECT_TICKS, 10);
            AltarEffects.apply(caster, target, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    EFFECT_TICKS, EFFECT_AMPLIFIER));
            AltarEffects.apply(caster, target, new MobEffectInstance(MobEffects.WEAKNESS,
                    EFFECT_TICKS, EFFECT_AMPLIFIER));
            AltarEffects.apply(caster, target, new MobEffectInstance(MobEffects.DIG_SLOWDOWN,
                    EFFECT_TICKS, EFFECT_AMPLIFIER));
            AltarEffects.apply(caster, target, new MobEffectInstance(MobEffects.BLINDNESS,
                    EFFECT_TICKS, EFFECT_AMPLIFIER));
            if (LindverCombatController.dealAttributedDamage(caster, target,
                    caster.damageSources().source(ModDamageTypes.SHENRON_VOID, caster), 8.0F)) {
                rewardHit(caster, cast);
                LindverTacticalAI.trapHit(caster,target);
            }else if(ShenronStunHandler.isStunned(target))LindverTacticalAI.trapHit(caster,target);
        }
    }

    private static void rewardHit(LindverEntity caster, int cast) {
        CompoundTag data = caster.getPersistentData();
        if (cast > 0 && data.getInt(CAST) == cast && data.getInt(HIT_CAST) != cast) {
            data.putInt(HIT_CAST, cast);
            LindverRageSystem.onSkillHit(caster);
        }
    }

    private static Vec3 findDashDestination(ServerLevel level, LindverEntity caster,
                                            LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster))
            return caster.position().add(Vec3.directionFromRotation(0, caster.getYRot()).scale(4));
        Vec3 from = caster.position();
        Vec3 backward = from.subtract(target.position());
        backward = new Vec3(backward.x, 0.0D, backward.z);
        if (backward.lengthSqr() < 0.005D) {
            double yaw = Math.toRadians(caster.getYRot());
            backward = new Vec3(Math.sin(yaw), 0.0D, -Math.cos(yaw));
        }
        backward = backward.normalize();
        for (double length : new double[] {7.0D, 5.5D, 4.0D}) {
            for (double degrees : new double[] {0.0D, 22.5D, -22.5D, 45.0D, -45.0D}) {
                double radians = Math.toRadians(degrees);
                double dx = backward.x * Math.cos(radians) - backward.z * Math.sin(radians);
                double dz = backward.x * Math.sin(radians) + backward.z * Math.cos(radians);
                Vec3 at = from.add(dx * length, 0.0D, dz * length);
                BlockPos check = BlockPos.containing(at);
                if (!level.hasChunkAt(check)) continue;
                Vec3 scanFrom = at.add(0.0D, 0.2D, 0.0D);
                Vec3 scanTo = at.add(0.0D, -3.0D, 0.0D);
                HitResult floor = level.clip(new ClipContext(scanFrom, scanTo,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (floor.getType() == HitResult.Type.MISS) continue;
                Vec3 end = new Vec3(at.x, floor.getLocation().y + 0.035D, at.z);
                if (!LindverMidSkillSupport.safeFloor(level, caster, end)
                        || Math.abs(end.y - from.y) > 1.25D
                        || end.distanceToSqr(target.position()) < from.distanceToSqr(target.position()))
                    continue;
                int steps = Math.max(12, (int) Math.ceil(from.distanceTo(end) * 4.0D));
                boolean clear = true;
                for (int i = 1; i <= steps; i++) {
                    Vec3 p = from.lerp(end, i / (double) steps);
                    if (!level.hasChunkAt(BlockPos.containing(p))
                            || !level.noCollision(caster,
                                    caster.getBoundingBox().move(p.subtract(from)))) {
                        clear = false;
                        break;
                    }
                }
                if (clear) return end;
            }
        }
        return null;
    }

    private static boolean moveSafely(ServerLevel level, LindverEntity caster, Vec3 to) {
        return LindverMidSkillSupport.move(level, caster, to);
    }

    private static boolean finite(Vec3 p) {
        return Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    private static void putPoint(CompoundTag data, Vec3 p, String x, String y, String z) {
        data.putDouble(x, p.x);
        data.putDouble(y, p.y);
        data.putDouble(z, p.z);
    }

    private static Vec3 getPoint(CompoundTag data, String x, String y, String z) {
        return new Vec3(data.getDouble(x), data.getDouble(y), data.getDouble(z));
    }

    /** Only the short dash ends; the shadow keeps its six-second world timer. */
    public static void finish(LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        caster.setNoGravity(false);
        caster.fallDistance = 0.0F;
        caster.setLateSkillPose(LindverLateSkillRules.NONE);
        data.remove(ACTIVE);
        data.remove(FROM_X);
        data.remove(FROM_Y);
        data.remove(FROM_Z);
        data.remove(TO_X);
        data.remove(TO_Y);
        data.remove(TO_Z);
    }
    public static boolean hasPendingTrap(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        Entity found = data.hasUUID(TRAP_UUID) ? level.getEntity(data.getUUID(TRAP_UUID)) : null;
        return found instanceof LindverShadeEntity shade
                && !shade.isRemoved() && shade.isTrapOwnedBy(caster);
    }

    public static void cancel(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        Entity found = data.hasUUID(TRAP_UUID) ? level.getEntity(data.getUUID(TRAP_UUID)) : level.getEntity(data.getInt(LAST_TRAP_ID));
        if (found instanceof LindverShadeEntity shade && shade.isTrapOwnedBy(caster)) shade.discard();
        data.remove(TRAP_UUID);data.remove(LAST_TRAP_ID);
        finish(caster);
    }

}
