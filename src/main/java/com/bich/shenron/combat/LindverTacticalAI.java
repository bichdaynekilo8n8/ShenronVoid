package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import com.bich.shenron.combat.LindverMovementPolicy.State;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

/**
 * Server-only tactical layer. This class moves the boss BETWEEN skills only.
 * It never steers the body or teleports after a spear combo has been committed.
 */
public final class LindverTacticalAI {
    private static final String FOCUS_TAG = "ShenronVoidLindverFocus";
    private static final String BLINK_READY_TAG = "ShenronVoidLindverBlinkReady";
    private static final String LOST_SIGHT_TAG = "ShenronVoidLindverLostSight";
    private static final String NEXT_PATH_TAG = "ShenronVoidLindverNextPath";
    private static final String ORBIT_SIDE_TAG = "ShenronVoidLindverOrbitSide";
    private static final String ORBIT_UNTIL_TAG = "ShenronVoidLindverOrbitUntil";
    private static final String LAST_X_TAG = "ShenronVoidLindverLastX";
    private static final String LAST_Y_TAG = "ShenronVoidLindverLastY";
    private static final String LAST_Z_TAG = "ShenronVoidLindverLastZ";
    private static final String STUCK_TICKS_TAG = "ShenronVoidLindverStuckTicks";
    private static final String DODGE_READY_TAG = "ShenronVoidLindverDodgeReady";
    private static final String DODGE_UNTIL_TAG = "ShenronVoidLindverDodgeUntil";
    private static final String ORBIT_REST_TAG = "ShenronVoidLindverOrbitRest";
    private static final double SCAN_RANGE = 128.0D;
    private static final double SPEAR_REACH = 5.0D;
    private static final double MAX_LEAD = 1.2D;

    private LindverTacticalAI() {}

    /** Latest aggressor wins; otherwise retain the previous victim across distance. */
    public static LivingEntity selectTarget(ServerLevel level, LindverEntity boss, UUID aggressor) {
        CompoundTag data = boss.getPersistentData();
        LivingEntity victim = findById(level, aggressor);
        if (isEnemy(level, boss, victim) && boss.distanceToSqr(victim) <= 96.0D * 96.0D) {
            remember(data, victim);
            return victim;
        }
        LivingEntity previous = data.hasUUID(FOCUS_TAG)
                ? findById(level, data.getUUID(FOCUS_TAG)) : null;
        if (!isEnemy(level, boss, previous)) previous = null;
        LivingEntity current = boss.getTarget();
        if (previous == null && isEnemy(level, boss, current)) previous = current;
        if (previous != null && boss.distanceToSqr(previous) <= SCAN_RANGE * SCAN_RANGE
                && boss.tickCount % 10 != 0) return previous;
        LivingEntity nearest = level.getEntitiesOfClass(ServerPlayer.class,
                boss.getBoundingBox().inflate(SCAN_RANGE),
                player -> isEnemy(level, boss, player)).stream()
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(boss)))
                .orElse(null);
        // Hysteresis avoids rapid multiplayer target-swaps, but a nearby
        // opponent can replace a distant/stale focus without waiting for death.
        if (previous != null && nearest != null && boss.distanceToSqr(previous)
                <= Math.max(64.0D, boss.distanceToSqr(nearest) * 1.6D))
            victim = previous;
        else victim = nearest != null ? nearest : previous;
        if (victim != null) remember(data, victim);
        else data.remove(FOCUS_TAG);
        return victim;
    }

    private static void remember(CompoundTag data, LivingEntity enemy) {
        data.putUUID(FOCUS_TAG, enemy.getUUID());
    }

    private static LivingEntity findById(ServerLevel level, UUID id) {
        if (id == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
        Entity entity = player == null ? level.getEntity(id) : player;
        return entity instanceof LivingEntity living ? living : null;
    }

    public static boolean isEnemy(ServerLevel level, LindverEntity boss, LivingEntity enemy) {
        if (boss == null || level == null) return false;
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(boss);
        UUID ownerId = boss.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                ? boss.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG) : null;
        return enemy != null && enemy != boss && enemy.isAlive() && !enemy.isRemoved()
                && enemy.level() == level
                && (!boss.isPhaseFiveShadow()
                    || (boss.isPhaseFiveUltimateShadow()
                        ? ShenronPhase5LindverUltimateShadow.mayDamage(level, boss, enemy)
                        : ShenronPhase5LindverShadow.isLockedVictim(boss, enemy)))
                && !(enemy instanceof LindverEntity)
                && (ownerId == null || !ownerId.equals(enemy.getUUID()))
                && !(enemy instanceof ShenronBossEntity shenron && ownerId != null
                        && ownerId.equals(shenron.getAllianceRootUUID()))
                && enemy != owner
                // Shenron's clones, wardens and other allied summons share its alliance.
                // Vanilla team checks on Lindver itself do not know the linked owner.
                && (owner == null || !owner.isAlliedTo(enemy))
                && !boss.isAlliedTo(enemy)
                && !(enemy instanceof Player player
                        && (player.isCreative() || player.isSpectator()));
    }

    /**
     * Keep a living spear-fighting distance instead of running in a straight line.
     * Path requests are deliberately staggered, while genuine stalls, cover and
     * escape attempts are solved by the collision-checked blink.
     */
    public static void pursue(ServerLevel level, LindverEntity boss, LivingEntity target) {
        if (!boss.isGroundMovementAllowed()) return;
        if (!isEnemy(level, boss, target)) {
            boss.getNavigation().stop();
            boss.setMovementState(State.IDLE);
            return;
        }
        if (!boss.onGround()) {
            boss.getNavigation().stop();
            boss.setMovementState(State.LANDING);
            return;
        }
        CompoundTag data = boss.getPersistentData();
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        boolean visible = boss.hasLineOfSight(target);
        int lost = visible ? 0 : Math.min(100, data.getInt(LOST_SIGHT_TAG) + 1);
        data.putInt(LOST_SIGHT_TAG, lost);
        double dx = target.getX() - boss.getX();
        double dz = target.getZ() - boss.getZ();
        double distance = Math.hypot(dx, dz);

        // A short sidestep is a locomotion decision, never a damage immunity roll.
        if (visible && distance < 7.0D && target.swinging
                && now >= data.getLong(DODGE_READY_TAG)) {
            data.putLong(DODGE_UNTIL_TAG, now + 10);
            data.putLong(DODGE_READY_TAG, now + 55 + boss.getRandom().nextInt(26));
        }
        int side = data.getInt(ORBIT_SIDE_TAG);
        if (side == 0 || now >= data.getLong(ORBIT_REST_TAG)) {
            side = boss.getRandom().nextBoolean() ? 1 : -1;
            data.putInt(ORBIT_SIDE_TAG, side);
            data.putLong(ORBIT_UNTIL_TAG, now + 20 + boss.getRandom().nextInt(21));
            data.putLong(ORBIT_REST_TAG, now + 55 + boss.getRandom().nextInt(31));
        }
        State previous = boss.getMovementState();
        State next = LindverMovementPolicy.choose(previous, distance,
                target.getY() - boss.getY(), visible,
                now < data.getLong(DODGE_UNTIL_TAG), now < data.getLong(ORBIT_UNTIL_TAG));
        boss.setMovementState(next);
        // Only the head follows the enemy; MoveControl owns the walking direction.
        boss.getLookControl().setLookAt(target, 20.0F, 25.0F);

        if (!data.contains(LAST_X_TAG)) rememberPosition(data, boss);
        if (boss.tickCount % 5 == 0) {
            double movedX = boss.getX() - data.getDouble(LAST_X_TAG);
            double movedZ = boss.getZ() - data.getDouble(LAST_Z_TAG);
            boolean wantsPath = next != State.HOLD && next != State.IDLE;
            int stalled = wantsPath && movedX * movedX + movedZ * movedZ < 0.025D
                    ? Math.min(100, data.getInt(STUCK_TICKS_TAG) + 5)
                    : Math.max(0, data.getInt(STUCK_TICKS_TAG) - 10);
            // Failed/finished paths count too; otherwise an unreachable victim never triggers rescue.
            data.putInt(STUCK_TICKS_TAG, stalled);
            rememberPosition(data, boss);
        }
        boolean escaped = boss.distanceToSqr(target) > 28.0D * 28.0D;
        boolean obstructed = lost >= 40;
        boolean stuck = data.getInt(STUCK_TICKS_TAG) >= 35;
        if ((escaped || obstructed || stuck) && now >= data.getLong(BLINK_READY_TAG)) {
            data.putLong(BLINK_READY_TAG, now + 60 + boss.getRandom().nextInt(31));
            if (blinkNear(level, boss, target, false)) {
                data.putInt(LOST_SIGHT_TAG, 0);
                data.putInt(STUCK_TICKS_TAG, 0);
                data.putLong(NEXT_PATH_TAG, now + 5);
                rememberPosition(data, boss);
                boss.setMovementState(State.HOLD);
                return;
            }
        }
        if (next == State.HOLD || next == State.IDLE) {
            boss.getNavigation().stop();
            return;
        }
        // Keep a path stable between decisions, even after a failed path request.
        if (next == previous && now < data.getLong(NEXT_PATH_TAG)) return;
        data.putLong(NEXT_PATH_TAG, now + (next == State.EVADE ? 8 : 10));

        Vec3 future = target.position().add(lead(target, 2.0D));
        Vec3 radial = boss.position().subtract(future).multiply(1.0D, 0.0D, 1.0D);
        if (radial.horizontalDistanceSqr() < 0.0025D)
            radial = new Vec3(-target.getLookAngle().x, 0.0D, -target.getLookAngle().z);
        if (radial.horizontalDistanceSqr() < 0.0025D) radial = new Vec3(1, 0, 0);
        radial = radial.normalize();
        // Ring destinations stay between 5 and 6 blocks; no unbounded strafing impulse.
        double angle = next == State.EVADE ? 0.60D : next == State.ORBIT ? 0.32D : 0.0D;
        double[] offsets = {angle * side, -angle * side, 0.0D, 0.55D * side, -0.55D * side};
        for (double offset : offsets) {
            double cos = Math.cos(offset), sin = Math.sin(offset);
            double rx = radial.x * cos - radial.z * sin;
            double rz = radial.x * sin + radial.z * cos;
            double x = future.x + rx * 5.5D;
            double z = future.z + rz * 5.5D;
            double y = findStandingY(level, boss, x, z, target.getY());
            if (!Double.isFinite(y)) continue;
            var path = boss.getNavigation().createPath(BlockPos.containing(x, y, z), 0);
            if (path == null || !path.canReach()) continue;
            double speed = next == State.EVADE ? 1.10D
                    : next == State.APPROACH && distance > 10.0D ? 1.04D : 0.72D;
            if (boss.getNavigation().moveTo(path, speed)) return;
        }
        // Stop a stale path instead of falling back to an unchecked cliff/liquid destination.
        boss.getNavigation().stop();
    }

    private static void rememberPosition(CompoundTag data, LindverEntity boss) {
        data.putDouble(LAST_X_TAG, boss.getX());
        data.putDouble(LAST_Y_TAG, boss.getY());
        data.putDouble(LAST_Z_TAG, boss.getZ());
    }

    /**
     * Deterministic collision-checked formation: behind, flanks, then front.
     * Never appears in solid blocks or behind a wall relative to the victim.
     */
    public static boolean blinkNear(ServerLevel level, LindverEntity boss,
                                    LivingEntity target, boolean attackBlink) {
        if (!isEnemy(level, boss, target) || !boss.isAlive()
                || (boss.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || ShenronStunHandler.isStunned(boss)) return false;
        Vec3 look = target.getLookAngle();
        double baseAngle = Math.atan2(-look.z, -look.x);
        double[] angleOffsets = {0.0D, Math.PI / 4, -Math.PI / 4,
                Math.PI / 2, -Math.PI / 2, Math.PI * 3 / 4,
                -Math.PI * 3 / 4, Math.PI};
        double[] radii = attackBlink ? new double[]{3.3D, 4.0D, 4.5D}
                : new double[]{5.5D, 5.0D, 6.0D};
        Vec3 predicted = target.position().add(lead(target, attackBlink ? 1.5D : 2.0D));
        for (double radius : radii) {
            for (double offset : angleOffsets) {
                double angle = baseAngle + offset;
                double x = predicted.x + Math.cos(angle) * radius;
                double z = predicted.z + Math.sin(angle) * radius;
                double y = findStandingY(level, boss, x, z, target.getY());
                if (!Double.isFinite(y) && !attackBlink)
                    y = findStandingY(level, boss, x, z, target.getY(), 24);
                // No airborne fallback: ground pursuit never teleports over an abyss.
                if (!Double.isFinite(y)) continue;
                if (Math.hypot(x - target.getX(), z - target.getZ())
                        < (attackBlink ? 3.0D : 4.8D)) continue;
                if (y <= level.getMinBuildHeight() + 1
                        || y >= level.getMaxBuildHeight() - 3) continue;
                Vec3 shift = new Vec3(x - boss.getX(), y - boss.getY(), z - boss.getZ());
                AABB box = boss.getBoundingBox().move(shift);
                if (!level.noCollision(boss, box)) continue;
                Vec3 eye = new Vec3(x, y + boss.getEyeHeight(), z);
                HitResult wall = level.clip(new ClipContext(eye, target.getEyePosition(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (wall.getType() != HitResult.Type.MISS) continue;

                level.sendParticles(ParticleTypes.PORTAL, boss.getX(),
                        boss.getY() + 1.0D, boss.getZ(),
                        attackBlink ? 20 : 16, 0.45D, 0.75D, 0.45D, 0.08D);
                boss.getNavigation().stop();
                boss.teleportTo(x, y, z);
                boss.setDeltaMovement(Vec3.ZERO);
                boss.setZza(0.0F);
                boss.setXxa(0.0F);
                boss.fallDistance = 0.0F;
                level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0D, z,
                        attackBlink ? 26 : 18, 0.4D, 0.8D, 0.4D, 0.09D);
                if (attackBlink) {
                    level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT,
                            SoundSource.HOSTILE, 0.85F, 1.2F);
                }
                aimAt(boss, target, 1.5D, true);
                return true;
            }
        }
        return false;
    }

    /** Prefer a solid floor when teleporting; do not embed the model in blocks. */
    private static double findStandingY(ServerLevel level, LindverEntity boss,
                                        double x, double z, double desiredY) {
        return findStandingY(level, boss, x, z, desiredY, 3);
    }

    private static double findStandingY(ServerLevel level, LindverEntity boss,
                                        double x, double z, double desiredY, int searchDown) {
        int highest = Mth.floor(Math.min(level.getMaxBuildHeight() - 3, desiredY + 2.0D));
        int lowest = Math.max(level.getMinBuildHeight() + 1, Mth.floor(desiredY - searchDown));
        for (int feetY = highest; feetY >= lowest; feetY--) {
            double standingY = feetY;
            AABB box = boss.getBoundingBox().move(x - boss.getX(),
                    standingY - boss.getY(), z - boss.getZ());
            if (!isSafeStandingBox(level, boss, box)) continue;
            return standingY;
        }
        return Double.NaN;
    }

    /** Shared with Phase 4 materialization and emergency void recovery. */
    public static boolean canStandAt(ServerLevel level, LindverEntity boss, Vec3 feet) {
        if (!Double.isFinite(feet.x) || !Double.isFinite(feet.y) || !Double.isFinite(feet.z))
            return false;
        AABB box = boss.getBoundingBox().move(feet.subtract(boss.position()));
        return box.minY >= level.getMinBuildHeight() + 1
                && box.maxY < level.getMaxBuildHeight()
                && isSafeStandingBox(level, boss, box);
    }

    /** Check the entire footprint, fluid/hazard clearance, loaded chunks and border. */
    private static boolean isSafeStandingBox(ServerLevel level, LindverEntity boss, AABB box) {
        BlockPos min = BlockPos.containing(box.minX + 0.001D, box.minY - 0.05D, box.minZ + 0.001D);
        BlockPos max = BlockPos.containing(box.maxX - 0.001D, box.maxY, box.maxZ - 0.001D);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                BlockPos floor = new BlockPos(x, min.getY(), z);
                if (!level.hasChunkAt(floor) || !level.getWorldBorder().isWithinBounds(floor)) return false;
                var support = level.getBlockState(floor);
                if (!support.isFaceSturdy(level, floor, Direction.UP) || isHazard(level, floor)) return false;
                for (int y = min.getY() + 1; y <= max.getY(); y++) {
                    if (isHazard(level, new BlockPos(x, y, z))) return false;
                }
            }
        }
        return level.noCollision(boss, box);
    }

    private static boolean isHazard(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return !state.getFluidState().isEmpty() || state.is(BlockTags.FIRE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW);
    }

    /** Returns the same yaw used by Minecraft's body renderer and hit arc. */
    public static float aimAt(LindverEntity boss, LivingEntity target,
                              double leadTicks, boolean instant) {
        Vec3 future = target.position().add(lead(target, leadTicks));
        double dx = future.x - boss.getX();
        double dz = future.z - boss.getZ();
        if (dx * dx + dz * dz < 0.0025D) return boss.getYRot();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (instant) {
            boss.setYRot(yaw);
            boss.setYHeadRot(yaw);
            boss.setYBodyRot(yaw);
            // Stop a one-frame visual snap from the old heading after a blink.
            boss.yRotO = yaw;
            boss.yHeadRotO = yaw;
            boss.yBodyRotO = yaw;
            return yaw;
        }
        float bodyYaw = Mth.approachDegrees(boss.getYRot(), yaw, 14.0F);
        boss.setYRot(bodyYaw);
        boss.setYBodyRot(Mth.approachDegrees(boss.yBodyRot, yaw, 12.0F));
        boss.setYHeadRot(Mth.approachDegrees(boss.getYHeadRot(), yaw, 20.0F));
        return bodyYaw;
    }

    private static Vec3 lead(LivingEntity target, double ticks) {
        Vec3 move = target.getDeltaMovement();
        if (!Double.isFinite(move.x) || !Double.isFinite(move.z)) return Vec3.ZERO;
        Vec3 horizontal = new Vec3(move.x * ticks, 0.0D, move.z * ticks);
        double lengthSq = horizontal.lengthSqr();
        return lengthSq > MAX_LEAD * MAX_LEAD
                ? horizontal.scale(MAX_LEAD / Math.sqrt(lengthSq)) : horizontal;
    }

    /** Closest-point hitbox range, instead of inaccurate entity-center range. */
    public static boolean inSpearArc(LindverEntity boss, LivingEntity enemy, float lockedYaw) {
        Vec3 origin = new Vec3(boss.getX(),
                boss.getY() + boss.getBbHeight() * 0.55D, boss.getZ());
        AABB bounds = enemy.getBoundingBox();
        double x = Mth.clamp(origin.x, bounds.minX, bounds.maxX);
        double y = Mth.clamp(origin.y, bounds.minY, bounds.maxY);
        double z = Mth.clamp(origin.z, bounds.minZ, bounds.maxZ);
        if (origin.distanceToSqr(x, y, z) > SPEAR_REACH * SPEAR_REACH) return false;
        double dx = x - origin.x;
        double dz = z - origin.z;
        if (dx * dx + dz * dz < 0.01D) {
            dx = enemy.getX() - boss.getX();
            dz = enemy.getZ() - boss.getZ();
        }
        if (dx * dx + dz * dz < 0.01D) return true;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Math.abs(Mth.wrapDegrees(yaw - lockedYaw)) <= 75.0F;
    }
}
