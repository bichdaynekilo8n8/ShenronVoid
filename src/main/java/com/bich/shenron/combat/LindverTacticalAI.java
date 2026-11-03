package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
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
    private static final double SCAN_RANGE = 128.0D;
    private static final double SPEAR_REACH = 5.0D;
    private static final double MAX_LEAD = 1.2D;

    private LindverTacticalAI() {}

    /** Latest aggressor wins; otherwise retain the previous victim across distance. */
    public static LivingEntity selectTarget(ServerLevel level, LindverEntity boss, UUID aggressor) {
        CompoundTag data = boss.getPersistentData();
        LivingEntity victim = findById(level, aggressor);
        if (isEnemy(level, boss, victim)) {
            remember(data, victim);
            return victim;
        }
        victim = data.hasUUID(FOCUS_TAG) ? findById(level, data.getUUID(FOCUS_TAG)) : null;
        if (isEnemy(level, boss, victim)) return victim;
        victim = boss.getTarget();
        if (isEnemy(level, boss, victim)) {
            remember(data, victim);
            return victim;
        }
        victim = level.getEntitiesOfClass(ServerPlayer.class,
                boss.getBoundingBox().inflate(SCAN_RANGE),
                player -> isEnemy(level, boss, player)).stream()
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(boss)))
                .orElse(null);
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
        return enemy != null && enemy != boss && enemy.isAlive() && enemy.level() == level
                && !(enemy instanceof LindverEntity)
                && enemy != ShenronPhase4Controller.findOwner(boss)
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
        if (!isEnemy(level, boss, target)) {
            boss.getNavigation().stop();
            return;
        }
        CompoundTag data = boss.getPersistentData();
        boolean visible = boss.hasLineOfSight(target);
        int lost = visible ? 0 : Math.min(80, data.getInt(LOST_SIGHT_TAG) + 1);
        data.putInt(LOST_SIGHT_TAG, lost);

        long now = level.getGameTime();
        double distanceSqr = boss.distanceToSqr(target);
        if (!data.contains(LAST_X_TAG)) {
            data.putDouble(LAST_X_TAG, boss.getX());
            data.putDouble(LAST_Y_TAG, boss.getY());
            data.putDouble(LAST_Z_TAG, boss.getZ());
        }
        if (boss.tickCount % 5 == 0) {
            double dx = boss.getX() - data.getDouble(LAST_X_TAG);
            double dy = boss.getY() - data.getDouble(LAST_Y_TAG);
            double dz = boss.getZ() - data.getDouble(LAST_Z_TAG);
            int stuck = data.getInt(STUCK_TICKS_TAG);
            if (distanceSqr > 6.0D * 6.0D && !boss.getNavigation().isDone()
                    && dx * dx + dy * dy + dz * dz < 0.035D) {
                stuck = Math.min(60, stuck + 5);
            } else {
                stuck = Math.max(0, stuck - 7);
            }
            data.putInt(STUCK_TICKS_TAG, stuck);
            data.putDouble(LAST_X_TAG, boss.getX());
            data.putDouble(LAST_Y_TAG, boss.getY());
            data.putDouble(LAST_Z_TAG, boss.getZ());
        }

        boolean escaped = distanceSqr > 24.0D * 24.0D;
        boolean obstructed = lost >= 12 && distanceSqr > 7.0D * 7.0D;
        boolean stuck = data.getInt(STUCK_TICKS_TAG) >= 20;
        if ((escaped || obstructed || stuck)
                && now >= data.getLong(BLINK_READY_TAG)) {
            // A failed teleport also gets a cooldown: no expensive per-tick retry storm.
            data.putLong(BLINK_READY_TAG, now + 14 + boss.getRandom().nextInt(9));
            if (blinkNear(level, boss, target, false)) {
                data.putInt(LOST_SIGHT_TAG, 0);
                data.putInt(STUCK_TICKS_TAG, 0);
            }
        }

        aimAt(boss, target, 1.5D, false);
        if (now < data.getLong(NEXT_PATH_TAG) && !boss.getNavigation().isDone()) return;

        Vec3 future = target.position().add(lead(target, 3.0D));
        Vec3 away = boss.position().subtract(future);
        double horizontal = Math.hypot(away.x, away.z);
        if (horizontal < 0.01D) {
            Vec3 look = target.getLookAngle();
            away = new Vec3(-look.x, 0.0D, -look.z);
            horizontal = Math.max(0.01D, Math.hypot(away.x, away.z));
        }

        double radialX = away.x / horizontal;
        double radialZ = away.z / horizontal;
        int side = data.getInt(ORBIT_SIDE_TAG);
        if (side == 0 || now >= data.getLong(ORBIT_UNTIL_TAG)) {
            side = side == 0 ? (boss.getRandom().nextBoolean() ? 1 : -1) : -side;
            data.putInt(ORBIT_SIDE_TAG, side);
            data.putLong(ORBIT_UNTIL_TAG, now + 28 + boss.getRandom().nextInt(33));
        }
        double tangentX = -radialZ * side;
        double tangentZ = radialX * side;
        double separation = boss.distanceTo(target);
        double destinationX;
        double destinationZ;
        if (separation < 3.4D) {
            // Give the spear room while sliding off the target's attack line.
            destinationX = boss.getX() + radialX * 2.8D + tangentX * 1.25D;
            destinationZ = boss.getZ() + radialZ * 2.8D + tangentZ * 1.25D;
        } else if (separation <= 6.4D
                && Math.abs(boss.getY() - target.getY()) <= 1.6D) {
            // Orbit in the 5-block threat band; never freeze like a turret.
            destinationX = future.x + radialX * 5.15D + tangentX * 2.45D;
            destinationZ = future.z + radialZ * 5.15D + tangentZ * 2.45D;
        } else {
            // Intercept the predicted route, with a small lateral approach.
            destinationX = future.x + radialX * 5.0D + tangentX * 0.75D;
            destinationZ = future.z + radialZ * 5.0D + tangentZ * 0.75D;
        }
        // Find a valid standing position near the desired destination.
        double groundY = findStandingY(
                level,
                boss,
                destinationX,
                destinationZ,
                target.getY()
        );

        double destinationY = Double.isFinite(groundY)
                ? groundY
                : target.getY();

// Prefer tactical ground navigation.
        boolean pathStarted = boss.getNavigation().moveTo(
                destinationX,
                destinationY,
                destinationZ,
                1.04D
        );

// If the tactical position cannot be reached,
// fall back to a direct path toward the target.
        if (!pathStarted && distanceSqr > 49.0D) {
            boss.getNavigation().moveTo(target, 1.04D);
        }

        // Avoid continuously recalculating navigation every tick.
        data.putLong(
                NEXT_PATH_TAG,
                now + 5 + boss.getRandom().nextInt(4)
        );
    }

    /**
     * Deterministic collision-checked formation: behind, flanks, then front.
     * Never appears in solid blocks or behind a wall relative to the victim.
     */
    public static boolean blinkNear(ServerLevel level, LindverEntity boss,
                                    LivingEntity target, boolean attackBlink) {
        Vec3 look = target.getLookAngle();
        double baseAngle = Math.atan2(-look.z, -look.x);
        double[] angleOffsets = {0.0D, Math.PI / 4, -Math.PI / 4,
                Math.PI / 2, -Math.PI / 2, Math.PI * 3 / 4,
                -Math.PI * 3 / 4, Math.PI};
        double[] radii = {2.7D, 3.3D, 4.0D};
        Vec3 predicted = target.position().add(lead(target, attackBlink ? 1.5D : 2.0D));
        for (double radius : radii) {
            for (double offset : angleOffsets) {
                double angle = baseAngle + offset;
                double x = predicted.x + Math.cos(angle) * radius;
                double z = predicted.z + Math.sin(angle) * radius;
                double y = findStandingY(level, boss, x, z, target.getY());
                // Airborne prey still can be chased: briefly teleport beside
                // them, then let normal gravity pull Lindver down again.
                if (!Double.isFinite(y))
                    y = target.getY() + target.getBbHeight() * 0.12D;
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
        int highest = Mth.floor(Math.min(level.getMaxBuildHeight() - 3, desiredY + 2.0D));
        int lowest = Math.max(level.getMinBuildHeight() + 1, highest - 14);
        for (int feetY = highest; feetY >= lowest; feetY--) {
            BlockPos support = BlockPos.containing(x, feetY - 0.1D, z);
            if (!level.hasChunkAt(support)
                    || !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP))
                continue;
            double standingY = support.getY() + 1.0D;
            AABB box = boss.getBoundingBox().move(x - boss.getX(),
                    standingY - boss.getY(), z - boss.getZ());
            if (level.noCollision(boss, box)) return standingY;
        }
        return Double.NaN;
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
