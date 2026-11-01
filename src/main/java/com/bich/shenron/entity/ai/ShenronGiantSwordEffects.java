package com.bich.shenron.entity.ai;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * VFX accompanying the synced GeckoLib sword. The previous dotted particle
 * sword was removed to avoid rendering two overlapping, differently sized
 * blades. Particles here are strictly cosmetic; server damage is unchanged.
 */
public final class ShenronGiantSwordEffects {
    private static final DustParticleOptions SILVER =
            new DustParticleOptions(new Vector3f(0.80F, 0.80F, 0.80F), 1.30F);
    private static final DustParticleOptions SHADOW =
            new DustParticleOptions(new Vector3f(0.20F, 0.20F, 0.20F), 1.25F);
    private static final DustParticleOptions WHITE =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.05F);

    private ShenronGiantSwordEffects() {}

    /** Smoke converges on the hilt/blade while it forms; energy feeds the edge. */
    public static void charge(ServerLevel level, ShenronBossEntity boss,
                              Vec3 facing, int elapsedTicks, double bladeLength) {
        if (elapsedTicks % 2 != 0) return;

        Vec3 grip = approximateGrip(boss, facing);
        double formed = Mth.clamp(elapsedTicks / 62.0D, 0.06D, 1.0D);
        double height = bladeLength * 0.82D * formed;
        boolean summoning = elapsedTicks < 66;

        // Vanilla smoke has no persistent homing target. Launch it INWARD
        // from a shrinking orbit at several points along the forming sword.
        for (int i = 0; i < (summoning ? 12 : 6); i++) {
            double angle = elapsedTicks * 0.11D + i * Math.PI * 0.618034D;
            double along = height * ((i * 0.37D + elapsedTicks * 0.017D) % 1.0D);
            Vec3 destination = grip.add(0.0D, along, 0.0D);
            double radius = summoning ? 2.0D - 0.7D * formed : 1.4D;
            Vec3 source = destination.add(Math.cos(angle) * radius,
                    Math.sin(angle * 1.7D) * 0.5D, Math.sin(angle) * radius);
            Vec3 velocity = destination.subtract(source).scale(summoning ? 0.18D : 0.22D);
            // count=0 uses xyz spread as the actual velocity, without random scatter.
            level.sendParticles(summoning && (i % 3 == 0)
                            ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    source.x, source.y, source.z, 0,
                    velocity.x, velocity.y, velocity.z, 1.0D);
            if (summoning && i % 3 == 1) emit(level, SHADOW, source);
            if (!summoning && (i & 1) == 0) {
                level.sendParticles(ParticleTypes.END_ROD,
                        source.x, source.y, source.z, 0,
                        velocity.x, velocity.y, velocity.z, 0.65D);
            }
        }

        if (elapsedTicks % 6 == 0) {
            Vec3 core = grip.add(0.0D, height * 0.65D, 0.0D);
            level.sendParticles(ModParticles.SHENRON_SWORD_SPARK.get(),
                    core.x, core.y, core.z, summoning ? 3 : 9,
                    0.32D, 0.65D, 0.32D, 0.025D);
        }
    }

    /** Fixed 3D warning sector: the same footprint and +/-7 block height as damage. */
    public static void warning(ServerLevel level, Vec3 origin, Vec3 direction,
                               double range, double halfAngleDegrees, int remainingTicks) {
        if ((remainingTicks & 1) != 0) return;
        double halfAngle = Math.toRadians(halfAngleDegrees);
        Vec3 left = rotate(direction, -halfAngle);
        Vec3 right = rotate(direction, halfAngle);
        for (double d = 1.5D; d <= range; d += 1.5D) {
            warnPoint(level, origin, left.scale(d), SHADOW);
            warnPoint(level, origin, right.scale(d), SILVER);
            if (((int) (d * 2.0D)) % 6 == 0) {
                // Airborne victims see the same danger boundary even without
                // ground beneath Shenron. The floor markers remain for walkers.
                for (double y : new double[]{-5.5D, -2.5D, 0.5D, 3.5D, 6.5D}) {
                    emit(level, SHADOW, origin.add(left.scale(d)).add(0, y, 0));
                    emit(level, SILVER, origin.add(right.scale(d)).add(0, y, 0));
                }
            }
            if (remainingTicks <= 10) {
                warnPoint(level, origin, direction.scale(d), WHITE);
            }
        }
        // The far arc completes the silhouette so the dodge area is obvious.
        for (int i = 0; i <= 12; i++) {
            double angle = -halfAngle + (2.0D * halfAngle * i / 12.0D);
            warnPoint(level, origin, rotate(direction, angle).scale(range), SILVER);
            if ((i & 1) == 0) {
                emit(level, SILVER, origin.add(rotate(direction, angle).scale(range))
                        .add(0.0D, 3.5D, 0.0D));
            }
        }
    }

    /**
     * The visible blade is now bound to the boss's right-hand GeoBone. Never
     * draw a second particle-shaped sword following a separate world-space
     * trajectory: that was the source of a visibly detached horizontal slash.
     * These particles are only anticipation sparks and a ground warning.
     */
    public static void swing(ServerLevel level, Vec3 origin, Vec3 direction,
                             int remainingTicks, int lockTicks,
                             double bladeLength, double halfAngleDegrees) {
        if (remainingTicks <= 0 || remainingTicks > lockTicks) return;
        if (remainingTicks <= 12 && remainingTicks % 2 == 0) {
            Vec3 handArea = origin.add(direction.scale(0.5D))
                    .add(0.0D, 1.7D, 0.0D);
            level.sendParticles(ModParticles.SHENRON_SWORD_SPARK.get(),
                    handArea.x, handArea.y, handArea.z,
                    4, 0.65D, 0.65D, 0.65D, 0.02D);
        }
        warning(level, origin, direction, bladeLength,
                halfAngleDegrees, remainingTicks);
    }

    public static void impact(ServerLevel level, Vec3 origin, Vec3 direction,
                              double range, double halfAngleDegrees) {
        Vec3 side = new Vec3(-direction.z, 0.0D, direction.x);
        double spread = Math.tan(Math.toRadians(halfAngleDegrees));
        for (int step = 0; step <= 20; step++) {
            double d = range * step / 20.0D;
            for (int lane = -2; lane <= 2; lane++) {
                double offset = d * spread * lane / 2.0D;
                Vec3 position = origin.add(direction.scale(d))
                        .add(side.scale(offset));
                Vec3 ground = onGround(level, position, origin.y);
                emit(level, lane == 0 ? WHITE : (lane % 2 == 0 ? SHADOW : SILVER), ground);
                if (lane == 0 && step % 5 == 0) {
                    emit(level, ModParticles.SHENRON_SWORD_IMPACT.get(), ground);
                }
                if (lane == 0 || lane == -2 || lane == 2) {
                    level.sendParticles(ParticleTypes.CLOUD,
                            ground.x, ground.y + 0.2D, ground.z,
                            2, 0.25D, 0.20D, 0.25D, 0.045D);
                }
            }
        }
        // The tip finishes vertically here. Distinguish the physical blade
        // landing from the wider 24-block shockwave that carries its damage.
        Vec3 landing = onGround(level, origin.add(direction.scale(
                ShenronGiantSwordEntity.IMPACT_FORWARD_DISTANCE)), origin.y);
        level.sendParticles(ModParticles.SHENRON_SWORD_IMPACT.get(),
                landing.x, landing.y + 0.1D, landing.z,
                3, 0.55D, 0.18D, 0.55D, 0.015D);
        level.sendParticles(ParticleTypes.CLOUD,
                landing.x, landing.y + 0.3D, landing.z,
                16, 1.25D, 0.40D, 1.25D, 0.07D);
        Vec3 tip = onGround(level, origin.add(direction.scale(range)), origin.y);
        level.sendParticles(ParticleTypes.EXPLOSION,
                tip.x, tip.y + 0.2D, tip.z, 3, 1.3D, 0.5D, 1.3D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD,
                tip.x, tip.y + 0.4D, tip.z, 22, 1.8D, 1.2D, 1.8D, 0.09D);
    }

    public static void interrupted(ServerLevel level, ShenronBossEntity boss) {
        level.sendParticles(ParticleTypes.CLOUD,
                boss.getX(), boss.getY() + 3.0D, boss.getZ(),
                26, 1.4D, 1.5D, 1.4D, 0.045D);
        level.sendParticles(SHADOW,
                boss.getX(), boss.getY() + 3.0D, boss.getZ(),
                24, 1.2D, 1.7D, 1.2D, 0.065D);
        level.sendParticles(ModParticles.SHENRON_SWORD_SPARK.get(),
                boss.getX(), boss.getY() + 3.0D, boss.getZ(),
                18, 1.0D, 1.2D, 1.0D, 0.04D);
    }

    /** Dissolution follows the wielder instead of dropping a blade on the ground. */
    public static void dissolve(ServerLevel level, ShenronBossEntity boss, int age) {
        if ((age & 1) != 0) return;
        Vec3 look = boss.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0.0D, look.z);
        if (forward.lengthSqr() < 0.001D) forward = new Vec3(0, 0, 1);
        Vec3 grip = approximateGrip(boss, forward.normalize());
        double progress = Mth.clamp(age / (double) ShenronGiantSwordEntity.AFTERMATH_TICKS,
                0.0D, 1.0D);
        for (int i = 0; i < 9; i++) {
            double angle = age * 0.23D + i * Math.PI * 2.0D / 9.0D;
            double distance = 0.3D + progress * 1.8D;
            Vec3 point = grip.add(Math.cos(angle) * distance,
                    (i / 8.0D) * 4.6D - 0.3D, Math.sin(angle) * distance);
            level.sendParticles(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    point.x, point.y, point.z, 1,
                    0.06D, 0.12D, 0.06D, 0.008D);
            if ((i & 3) == 0) emit(level, SILVER, point);
        }
    }

    /** Approximate the raised right hand only for world-space smoke effects. */
    private static Vec3 approximateGrip(ShenronBossEntity boss, Vec3 forward) {
        Vec3 side = new Vec3(-forward.z, 0.0D, forward.x);
        return boss.position().add(side.scale(0.48D))
                .add(forward.scale(0.35D)).add(0.0D, 2.45D, 0.0D);
    }

    private static void warnPoint(ServerLevel level, Vec3 origin,
                                  Vec3 offset, ParticleOptions options) {
        Vec3 place = onGround(level, origin.add(offset), origin.y);
        emit(level, options, place);
    }

    /** Scan only loaded blocks near the swing plane, never forcing a chunk load. */
    private static Vec3 onGround(ServerLevel level, Vec3 position, double originY) {
        BlockPos sample = BlockPos.containing(position);
        if (!level.hasChunkAt(sample)) {
            return new Vec3(position.x, originY + 0.10D, position.z);
        }
        int x = Mth.floor(position.x);
        int z = Mth.floor(position.z);
        int top = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(originY + 7.0D));
        int bottom = Math.max(level.getMinBuildHeight(), Mth.floor(originY - 10.0D));
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
        for (int y = top; y >= bottom; y--) {
            check.set(x, y, z);
            var shape = level.getBlockState(check).getCollisionShape(level, check);
            if (!shape.isEmpty()) {
                return new Vec3(position.x, y + shape.max(Direction.Axis.Y) + 0.08D,
                        position.z);
            }
        }
        return new Vec3(position.x, originY + 0.10D, position.z);
    }

    private static Vec3 rotate(Vec3 direction, double radians) {
        double c = Math.cos(radians);
        double s = Math.sin(radians);
        return new Vec3(direction.x * c - direction.z * s, 0.0D,
                direction.x * s + direction.z * c);
    }

    private static void emit(ServerLevel level, ParticleOptions effect, Vec3 point) {
        level.sendParticles(effect, point.x, point.y, point.z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
    }
}
