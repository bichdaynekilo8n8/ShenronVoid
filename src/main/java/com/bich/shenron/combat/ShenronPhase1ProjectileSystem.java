package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.AbyssSlashOptions;
import com.bich.shenron.particle.VoidPulseOptions;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server-side, collision-checked magic bolts and flying slashes shared by all phases. */
public final class ShenronPhase1ProjectileSystem {
    private static final int MAX_ACTIVE_PROJECTILES = 32;
    private static final int MAX_FLIGHT_TICKS = 38;
    private static final double SLASH_SPEED = 3.0D;
    private static final float STONE_HARDNESS = 1.5F;
    private final List<Shot> shots = new ArrayList<>();

    private static final class Shot {
        private Vec3 position;
        private Vec3 velocity;
        private final LivingEntity trackedTarget;
        private final boolean slash;
        private final Set<UUID> hitEntities = new HashSet<>();
        private int ticksLeft = MAX_FLIGHT_TICKS;

        private Shot(Vec3 position, Vec3 velocity, LivingEntity trackedTarget, boolean slash) {
            this.position = position;
            this.velocity = velocity;
            this.trackedTarget = trackedTarget;
            this.slash = slash;
        }
    }

    public void clear() {
        shots.clear();
    }

    public boolean launch(ShenronBossEntity boss, LivingEntity target, boolean slash) {
        return launchInternal(boss, target, slash, Vec3.ZERO, true);
    }

    public int launchSlashVolley(ShenronBossEntity boss, LivingEntity target, int requestedCount) {
        int count = Math.max(1, Math.min(6, requestedCount));
        int launched = 0;
        for (int i = 0; i < count; i++) {
            Vec3 spread = new Vec3(
                    (boss.getRandom().nextDouble() - 0.5D) * 1.25D,
                    (boss.getRandom().nextDouble() - 0.5D) * 0.80D,
                    (boss.getRandom().nextDouble() - 0.5D) * 1.25D);
            if (launchInternal(boss, target, true, spread, i == 0)) launched++;
        }
        return launched;
    }

    private boolean launchInternal(ShenronBossEntity boss, LivingEntity target,
                                   boolean slash, Vec3 aimOffset, boolean playSound) {
        if (!(boss.level() instanceof ServerLevel level)
                || (!boss.isPhase1() && !boss.isPhase2()) || boss.isAwakening()
                || target == null || !target.isAlive() || boss.isAlliedTo(target)
                || (target instanceof Player player && (player.isCreative() || player.isSpectator()))
                || shots.size() >= MAX_ACTIVE_PROJECTILES) {
            return false;
        }

        Vec3 origin = boss.getEyePosition().add(0.0D, -0.25D, 0.0D);
        Vec3 targetVelocity = target.getDeltaMovement();
        double speed = slash ? SLASH_SPEED : 1.65D;
        double leadTicks = Math.min(5.0D, boss.distanceTo(target) / speed * 0.35D);
        Vec3 predicted = target.getEyePosition().add(targetVelocity.scale(leadTicks)).add(aimOffset);
        Vec3 direction = predicted.subtract(origin);
        if (direction.lengthSqr() < 0.0001D) return false;

        shots.add(new Shot(origin, direction.normalize().scale(speed), target, slash));
        if (playSound) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE,
                    slash ? 1.2F : 0.8F, slash ? 0.60F : 1.35F);
        }
        return true;
    }

    public void tick(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        if ((!boss.isPhase1() && !boss.isPhase2()) || boss.isAwakening()) {
            shots.clear();
            return;
        }

        Iterator<Shot> iterator = shots.iterator();
        while (iterator.hasNext()) {
            Shot shot = iterator.next();
            if (--shot.ticksLeft <= 0) {
                iterator.remove();
                continue;
            }

            // Mild steering is strong against moving players, but still allows dodging.
            LivingEntity tracked = shot.trackedTarget;
            if (tracked != null && tracked.isAlive() && tracked.level() == boss.level()
                    && !boss.isAlliedTo(tracked)
                    && !(tracked instanceof Player player && (player.isCreative() || player.isSpectator()))) {
                Vec3 wanted = tracked.getEyePosition().subtract(shot.position);
                if (wanted.lengthSqr() > 0.01D) {
                    double blend = shot.slash ? 0.13D : 0.18D;
                    Vec3 updated = shot.velocity.normalize().scale(1.0D - blend)
                            .add(wanted.normalize().scale(blend));
                    if (updated.lengthSqr() > 0.0001D) {
                        shot.velocity = updated.normalize().scale(shot.slash ? SLASH_SPEED : 1.65D);
                    }
                }
            }

            Vec3 from = shot.position;
            Vec3 next = from.add(shot.velocity);
            Vec3 end = next;
            Vec3 traceStart = from;
            boolean blocked = false;
            for (int blockCheck = 0; blockCheck < 5; blockCheck++) {
                HitResult blockHit = level.clip(new ClipContext(traceStart, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (blockHit.getType() != HitResult.Type.BLOCK) break;
                end = blockHit.getLocation();
                blocked = true;
                if (shot.slash && blockHit instanceof BlockHitResult blockResult
                        && tryBreakSoftBlock(level, boss, blockResult)) {
                    blocked = false;
                    traceStart = end.add(shot.velocity.normalize().scale(0.05D));
                    end = next;
                    continue;
                }
                break;
            }
            double radius = shot.slash ? 1.10D : 0.40D;

            AABB corridor = new AABB(from, end).inflate(radius);
            List<LivingEntity> victims = level.getEntitiesOfClass(
                    LivingEntity.class, corridor,
                    entity -> entity.isAlive() && entity != boss
                            && !boss.isAlliedTo(entity)
                            && !(entity instanceof Player player
                            && (player.isCreative() || player.isSpectator())));
            victims.sort(Comparator.comparingDouble(victim -> from.distanceToSqr(victim.position())));
            boolean removeShot = false;
            for (LivingEntity victim : victims) {
                if (shot.slash && shot.hitEntities.contains(victim.getUUID())) continue;
                AABB hitBox = victim.getBoundingBox().inflate(radius);
                if (!hitBox.contains(from) && hitBox.clip(from, end).isEmpty()) continue;
                boolean landed = shot.slash
                        ? ShenronCombatDamage.hitPhase1Mixed(
                        boss, victim, 12.0D, 0.10D, 12.0D, 0.05D)
                        : ShenronCombatDamage.hitPhase1Magic(boss, victim, 6.0D, 0.02D);
                if (shot.slash) shot.hitEntities.add(victim.getUUID());
                if (landed) boss.markSilverAfterglow(victim,
                        shot.slash ? 48 : 36, shot.slash ? 0.8F : 0.6F);
                if (shot.slash) {
                    level.sendParticles(ModParticles.ABYSS_SHARD.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 8, 0.32D, 0.38D, 0.32D, 0.09D);
                    level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 4, 0.24D, 0.24D, 0.24D, 0.07D);
                } else {
                    level.sendParticles(ParticleTypes.END_ROD,
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 6, 0.4D, 0.4D, 0.4D, 0.08D);
                }
                if (!shot.slash) { removeShot = true; break; }
            }
            if (removeShot) {
                iterator.remove();
                continue;
            }

            if (shot.slash) {
                emitAbyssSlashVisual(level, shot, end, blocked);
            } else {
                emitVoidPulseVisual(level, shot, end, blocked);
            }

            if (blocked) iterator.remove();
            else shot.position = next;
        }
    }

    /** A lightweight client mesh follows the exact server-tested bolt path. */
    private static void emitVoidPulseVisual(ServerLevel level, Shot shot,
                                            Vec3 position, boolean blocked) {
        Vec3 direction = shot.velocity;
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
        level.sendParticles(new VoidPulseOptions(yaw, pitch),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);

        // Required vanilla trail, unchanged in density from the original pulse.
        level.sendParticles(ParticleTypes.END_ROD,
                position.x, position.y, position.z, 2,
                0.10D, 0.10D, 0.10D, 0.0D);
        if (blocked) {
            level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                    position.x, position.y, position.z, 5,
                    0.12D, 0.12D, 0.12D, 0.045D);
        }
    }

    /**
     * All rendering is client-side, carried by short-lived particle snapshots.
     * The ribbon is 2.21 blocks wide (2 * 1.35 * 0.82), matching the slash's
     * 1.10-block collision inflation without changing its hit detection.
     */
    private static void emitAbyssSlashVisual(ServerLevel level, Shot shot,
                                              Vec3 position, boolean blocked) {
        Vec3 direction = shot.velocity;
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
        float scale = 0.82F;
        level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, 0),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        // Keep the visual budget bounded even with the existing 32-shot cap.
        if ((shot.ticksLeft & 1) == 0) {
            level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, 1),
                    position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, 2),
                    position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (shot.ticksLeft % 3 == 0) {
            level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                    position.x, position.y, position.z, 1, .09D, .09D, .09D, .015D);
            level.sendParticles(ModParticles.ABYSS_MIST.get(),
                    position.x, position.y, position.z, 1, .06D, .06D, .06D, .008D);
        }
        if (blocked) {
            level.sendParticles(ModParticles.ABYSS_SHARD.get(),
                    position.x, position.y, position.z, 7, .22D, .22D, .22D, .07D);
        }
    }

    private static boolean tryBreakSoftBlock(ServerLevel level, ShenronBossEntity boss,
                                             BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        return !state.isAir() && hardness >= 0.0F && hardness < STONE_HARDNESS
                && level.destroyBlock(pos, false, boss);
    }
}
