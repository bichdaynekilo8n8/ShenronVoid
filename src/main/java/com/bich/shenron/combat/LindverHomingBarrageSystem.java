package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.combat.LindverHomingBarragePacket.Stage;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverHomingOrbEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Skill 10 (AI weight 400): ascend, become fully protected, stop in midair,
 * launch five simultaneous homing orbs in each of five waves, then lock the
 * victim's position ONCE and perform a collision-safe physical dive.
 * Only the orbs are tagged "Truy sát"; the finishing dive never homes.
 */
public final class LindverHomingBarrageSystem {
    public static final int SELECTION_WEIGHT = 400;
    public static final double FINISH_TICK = 106.0D;
    private static final double ASCENT_END = 20.0D;
    private static final double FIRST_VOLLEY = 30.0D;
    private static final double WAVE_INTERVAL = 10.0D;
    private static final double DESCENT_START = 80.0D;
    private static final double IMPACT_TICK = 104.0D;
    private static final double MAX_RANGE = 26.0D;
    public static final double SLAM_RADIUS = 2.65D;
    private static final int VOLLEYS = 5;
    private static final int ORBS_PER_VOLLEY = 5;

    private static final String OWNED_ORBS = "ShenronVoidLindverBarrageOwnedOrbs";
    private static final String ACTIVE = "ShenronVoidLindverHomingBarrageActive";
    private static final String OLD_GRAVITY = "ShenronVoidLindverHomingBarrageOldGravity";
    private static final String LANDED = "ShenronVoidLindverHomingBarrageLanded";
    private static final String CAST = "ShenronVoidLindverHomingBarrageCast";
    private static final String HIT_CAST = "ShenronVoidLindverHomingBarrageHitCast";
    private static final String START_X = "ShenronVoidLindverHomingBarrageStartX";
    private static final String START_Y = "ShenronVoidLindverHomingBarrageStartY";
    private static final String START_Z = "ShenronVoidLindverHomingBarrageStartZ";
    private static final String HOVER_X = "ShenronVoidLindverHomingBarrageHoverX";
    private static final String HOVER_Y = "ShenronVoidLindverHomingBarrageHoverY";
    private static final String HOVER_Z = "ShenronVoidLindverHomingBarrageHoverZ";
    private static final String LAND_X = "ShenronVoidLindverHomingBarrageLandX";
    private static final String LAND_Y = "ShenronVoidLindverHomingBarrageLandY";
    private static final String LAND_Z = "ShenronVoidLindverHomingBarrageLandZ";

    private LindverHomingBarrageSystem() { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginLateSkill(level, caster, 10)
                || !LindverTacticalAI.isEnemy(level, caster, target) || isActive(caster)
                || !caster.onGround() || !caster.hasLineOfSight(target)
                || caster.distanceToSqr(target) > MAX_RANGE * MAX_RANGE
                || caster.distanceToSqr(target) < 4.0D * 4.0D) return 0;
        return findHover(level, caster) == null ? 0 : SELECTION_WEIGHT;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) == 0) return false;
        Vec3 start = caster.position();
        Vec3 hover = findHover(level, caster);
        if (hover == null) return false;
        CompoundTag data = caster.getPersistentData();
        ListTag live = new ListTag();
        for (Tag tag : data.getList(OWNED_ORBS, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag)tag;
            if (entry.hasUUID("Id") && level.getEntity(entry.getUUID("Id")) instanceof LindverHomingOrbEntity orb
                    && orb.isOwnedBy(caster)) live.add(entry);
        }
        data.put(OWNED_ORBS, live);
        int cast = data.getInt(CAST) + 1;
        data.putInt(CAST, cast);
        data.putBoolean(OLD_GRAVITY, caster.isNoGravity());
        data.putBoolean(LANDED, false);
        save(data, start, START_X, START_Y, START_Z);
        save(data, hover, HOVER_X, HOVER_Y, HOVER_Z);
        data.putBoolean(ACTIVE, true);
        caster.setEnergyBarrageHover(false);
        caster.setCombatAnimationActive(true);
        caster.setLateSkillPose(LindverLateSkillRules.BARRAGE_RISE);
        caster.getNavigation().stop();
        caster.setNoGravity(true);
        caster.setOnGround(false);
        caster.setDeltaMovement(Vec3.ZERO);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, start.x, start.y, start.z,
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 1.3F, 0.95F);
        return true;
    }

    /** One update per boss world tick, on the existing HP-accelerated clock. */
    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        if (!LindverMidSkillSupport.validCaster(level, caster, target)) { finish(caster); return; }
        CompoundTag data = caster.getPersistentData();
        Vec3 start = read(data, START_X, START_Y, START_Z);
        Vec3 hover = read(data, HOVER_X, HOVER_Y, HOVER_Z);
        if (!valid(start) || !valid(hover)) {
            finish(caster);
            return;
        }

        if (elapsed < DESCENT_START) {
            boolean stillRising = elapsed < ASCENT_END;
            double rise = Mth.clamp(elapsed / ASCENT_END, 0.0D, 1.0D);
            rise = rise * rise * (3.0D - 2.0D * rise);
            Vec3 position = stillRising ? start.lerp(hover, rise) : hover;
            if (!moveSafely(level, caster, position)) {
                finish(caster);
                return;
            }
            caster.setEnergyBarrageHover(!stillRising);
            caster.setLateSkillPose(stillRising ? LindverLateSkillRules.BARRAGE_RISE : LindverLateSkillRules.BARRAGE_HOVER);
        } else {
            caster.setEnergyBarrageHover(false);
            if (previous < DESCENT_START) {
                // Snapshot the victim's CURRENT location exactly once after
                // firing. The dive is NOT homing and can be dodged.
                Vec3 land = findLanding(level, caster, target, hover);
                Vec3 locked = land == null ? start : land;
                save(data, locked, LAND_X, LAND_Y, LAND_Z);
                LindverCombatController.lockLateFacing(caster, locked.subtract(hover));
                caster.setLateSkillPose(LindverLateSkillRules.BARRAGE_DIVE);
                LindverHomingBarragePacket.emit(level, caster, Stage.DIVE, locked, Vec3.ZERO, 0);
                level.playSound(null, hover.x, hover.y, hover.z,
                        SoundEvents.TRIDENT_RIPTIDE_2.value(), SoundSource.HOSTILE, 1.35F, 0.78F);
            }
            Vec3 landing = read(data, LAND_X, LAND_Y, LAND_Z);
            if (!valid(landing)) {
                finish(caster);
                return;
            }
            double t = Mth.clamp((elapsed - DESCENT_START)
                    / (IMPACT_TICK - DESCENT_START), 0.0D, 1.0D);
            // Ease out of the hover, then accelerate toward the locked spot.
            double sweep = t * t;
            if (!moveSafely(level, caster, hover.lerp(landing, sweep))) {
                finish(caster);
                return;
            }
            if (!data.getBoolean(LANDED) && elapsed >= IMPACT_TICK) {
                data.putBoolean(LANDED, true);
                caster.setNoGravity(false);
                caster.fallDistance = 0;
                caster.setLateSkillPose(LindverLateSkillRules.BARRAGE_LAND);
                slam(level, caster, target, landing, data.getInt(CAST));
            }
        }

        caster.setNoGravity(!data.getBoolean(LANDED));
        caster.fallDistance = 0;
        caster.setDeltaMovement(Vec3.ZERO);
        if (elapsed < IMPACT_TICK) caster.setOnGround(false);

        // All five bullets of a wave spawn on the SAME server tick. Five
        // separate threshold crossings yield precisely five waves/25 orbs.
        for (int wave = 0; wave < VOLLEYS; wave++) {
            double fire = FIRST_VOLLEY + wave * WAVE_INTERVAL;
            if (LindverLateSkillRules.crossed(previous, elapsed, fire))
                launchWave(level, caster, target, data.getInt(CAST), wave);
        }
    }

    private static void launchWave(ServerLevel level, LindverEntity caster,
                                   LivingEntity target, int cast, int wave) {
        Vec3 eye = CastingSockets.lindver(caster, "barrage_hover",
                caster.latePoseAge(0) * caster.getAccelerationMultiplier() % 10, CastingSockets.Socket.CHEST).point();
        Vec3 centerAim = target.getBoundingBox().getCenter().subtract(eye).normalize();
        Vec3 right = new Vec3(-centerAim.z, 0.0D, centerAim.x);
        if (right.lengthSqr() < 0.1D) right = new Vec3(1.0D, 0.0D, 0.0D);
        right = right.normalize();
        Vec3 up = centerAim.cross(right).normalize();
        int launched = 0;
        for (int i = 0; i < ORBS_PER_VOLLEY; i++) {
            double angle = i * Math.PI * 2.0D / ORBS_PER_VOLLEY
                    + wave * 0.33D;
            Vec3 outward = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 spawn = eye.add(outward.scale(0.72D)).add(centerAim.scale(0.6D));
            Vec3 initial = centerAim.add(outward.scale(0.14D)).normalize();
            if (LindverHomingOrbEntity.launch(level, caster, target, spawn, initial, cast)) {
                LindverCombatController.recordNativeRelease(caster, 10);
                launched++;
            }
        }
        if (launched > 0) LindverHomingBarragePacket.emit(level, caster, Stage.VOLLEY, eye, centerAim, launched);
        level.playSound(null, eye.x, eye.y, eye.z,
                SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.2F,
                1.25F + 0.12F * wave);
    }

    private static void slam(ServerLevel level, LindverEntity caster,
                             LivingEntity target, Vec3 land, int cast) {
        LindverHomingBarragePacket.emit(level, caster, Stage.SLAM, land, new Vec3(0, 1, 0), 1);
        level.playSound(null, land.x, land.y, land.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5F, 0.68F);
        if (!LindverTacticalAI.isEnemy(level, caster, target)) return;
        double dx = target.getX() - land.x;
        double dz = target.getZ() - land.z;
        if (dx * dx + dz * dz > SLAM_RADIUS * SLAM_RADIUS
                || target.getBoundingBox().maxY < land.y - 0.4D
                || target.getBoundingBox().minY > land.y + 3.0D) return;
        if (level.clip(new ClipContext(land.add(0.0D, 1.1D, 0.0D),
                target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getType() != HitResult.Type.MISS) return;

        double missing = Math.max(0.0D, target.getMaxHealth() - target.getHealth());
        float amount = (float) Math.min(Float.MAX_VALUE, 28.0D + missing * 0.08D);
        int oldIFrames = target.invulnerableTime;
        boolean hit;
        try {
            target.invulnerableTime = 0;
            hit = LindverCombatController.dealAttributedPhysicalDamage(caster, target, amount);
        } finally {
            target.invulnerableTime = Math.max(oldIFrames, target.invulnerableTime);
        }
        if (hit) onOrbHit(caster, cast); // Same +8 once-per-skill hit budget.
    }

    public static void onOrbHit(LindverEntity caster, int cast) {
        CompoundTag data = caster.getPersistentData();
        if (cast > 0 && data.getInt(CAST) == cast && data.getInt(HIT_CAST) != cast) {
            data.putInt(HIT_CAST, cast);
            LindverRageSystem.onSkillHit(caster);
        }
    }

    /** Find a clear, strictly vertical rise with no ghosting through ceilings. */
    private static Vec3 findHover(ServerLevel level, LindverEntity caster) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster))
            return caster.position().add(0, 6, 0);
        Vec3 start = caster.position();
        for (double height : new double[] {5.0D, 4.0D, 3.0D}) {
            Vec3 hover = start.add(0.0D, height, 0.0D);
            if (pathClear(level, caster, start, hover)) return hover;
        }
        return null;
    }

    /** Snapshot victim's location at dive time; never track during the dive. */
    private static Vec3 findLanding(ServerLevel level, LindverEntity caster,
                                    LivingEntity target, Vec3 hover) {
        Vec3 flat = new Vec3(target.getX() - hover.x, 0.0D, target.getZ() - hover.z);
        if (flat.lengthSqr() < 0.001D) flat = new Vec3(1.0D, 0.0D, 0.0D);
        flat = flat.normalize();
        for (double radius : new double[] {1.8D, 2.1D, 1.3D, 0.0D}) {
            for (double rotation : new double[] {0.0D, 45.0D, -45.0D,
                    90.0D, -90.0D, 180.0D}) {
                double rad = Math.toRadians(rotation);
                double rx = flat.x * Math.cos(rad) - flat.z * Math.sin(rad);
                double rz = flat.x * Math.sin(rad) + flat.z * Math.cos(rad);
                Vec3 planned = target.position().subtract(new Vec3(rx * radius, 0.0D, rz * radius));
                Vec3 floorFrom = planned.add(0.0D, 0.35D, 0.0D);
                Vec3 floorTo = planned.add(0.0D, -9.0D, 0.0D);
                if (!ChunkAvailability.hasChunk(level, BlockPos.containing(floorFrom))
                        || !ChunkAvailability.hasChunk(level, BlockPos.containing(floorTo))) continue;
                HitResult ground = level.clip(new ClipContext(floorFrom, floorTo,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (ground.getType() == HitResult.Type.MISS) continue;
                Vec3 landing = new Vec3(planned.x, ground.getLocation().y + 0.04D, planned.z);
                if (Math.abs(landing.y - hover.y) > 10.0D
                        || landing.y > hover.y - 2.0D) continue;
                if (LindverMidSkillSupport.safeFloor(level, caster, landing)
                        && pathClear(level, caster, hover, landing)) return landing;
            }
        }
        return null;
    }

    private static boolean pathClear(ServerLevel level, LindverEntity caster,
                                     Vec3 from, Vec3 to) {
        if (!valid(from) || !valid(to)) return false;
        int steps = Math.max(24, (int) Math.ceil(from.distanceTo(to) * 5.0D));
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, i / (double) steps);
            if (!ChunkAvailability.hasChunk(level, BlockPos.containing(point))
                    || !level.noCollision(caster,
                            caster.getBoundingBox().move(point.subtract(caster.position()))))
                return false;
        }
        return true;
    }

    private static boolean moveSafely(ServerLevel level, LindverEntity caster, Vec3 to) {
        return LindverMidSkillSupport.move(level, caster, to);
    }

    private static void save(CompoundTag tag, Vec3 value, String x, String y, String z) {
        tag.putDouble(x, value.x);
        tag.putDouble(y, value.y);
        tag.putDouble(z, value.z);
    }

    private static Vec3 read(CompoundTag tag, String x, String y, String z) {
        return new Vec3(tag.getDouble(x), tag.getDouble(y), tag.getDouble(z));
    }

    private static boolean valid(Vec3 p) {
        return Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    /** Always release invulnerability, gravity and hovering on any exit. */
    public static void finish(LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        caster.setEnergyBarrageHover(false);
        caster.setNoGravity(false);
        caster.fallDistance = 0;
        caster.setLateSkillPose(LindverLateSkillRules.NONE);
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(false);
        for (String key : new String[] {ACTIVE, OLD_GRAVITY, LANDED,
                START_X, START_Y, START_Z, HOVER_X, HOVER_Y, HOVER_Z,
                LAND_X, LAND_Y, LAND_Z}) data.remove(key);
    }

    public static void trackOrb(LindverEntity caster, LindverHomingOrbEntity orb) {
        ListTag list = caster.getPersistentData().getList(OWNED_ORBS, Tag.TAG_COMPOUND);
        CompoundTag entry = new CompoundTag();entry.putUUID("Id", orb.getUUID());list.add(entry);
        caster.getPersistentData().put(OWNED_ORBS, list);
    }
    public static void cancel(ServerLevel level, LindverEntity caster) {
        for (Tag tag : caster.getPersistentData().getList(OWNED_ORBS, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag)tag;
            if (entry.hasUUID("Id") && level.getEntity(entry.getUUID("Id")) instanceof LindverHomingOrbEntity orb
                    && orb.isOwnedBy(caster)) orb.discard();
        }
        caster.getPersistentData().remove(OWNED_ORBS);
        finish(caster);
    }
}
