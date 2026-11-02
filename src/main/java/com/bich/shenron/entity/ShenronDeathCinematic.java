package com.bich.shenron.entity;

import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Server-side part of the Ender Dragon-style death sequence.
 *
 * <p>The large, moving death rays are rendered in ShenronBossRenderer
 * on the client, just like the vanilla dragon. This class creates
 * large vanilla explosion and spark bursts. No custom
 * old armor-fracture or soul-orb effects are played. The body itself is
 * smoothly collapsed and lifted by ShenronBossEntity.</p>
 */
public final class ShenronDeathCinematic {
    // Radius 64 horizontally: a 128 x 128-block diameter footprint.
    private static final double FINAL_BLAST_RADIUS = 64.0D;
    private static final double INITIAL_SHOCKWAVE_RADIUS = 4.0D;
    private static final double SHOCKWAVE_HALF_HEIGHT = 24.0D;
    private static final DustParticleOptions CHARGE_DUST =
            new DustParticleOptions(new Vector3f(0.73F, 0.53F, 0.96F), 1.65F);

    private ShenronDeathCinematic() {
    }

    /** Ten-second buildup, with no Ender Dragon voice or roar. */
    public static void startCharge(ServerLevel level, ShenronBossEntity boss) {
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.8F, 0.58F);
        level.sendParticles(ParticleTypes.END_ROD,
                boss.getX(), boss.getY() + boss.getBbHeight() * 0.55D, boss.getZ(),
                52, 1.1D, 1.25D, 1.1D, 0.07D);
    }

    public static void tickCharge(ServerLevel level, ShenronBossEntity boss,
                                  int tick, int duration) {
        double fraction = Math.min(1.0D, tick / (double) duration);
        double x = boss.getX();
        double y = boss.getY() + boss.getBbHeight() * 0.58D;
        double z = boss.getZ();
        // Three cinematic beats: distant orbit, tightening helix, final compression.
        if (tick % (tick < 140 ? 3 : 2) == 0) {
            double radius = 9.0D - 8.05D * (fraction * fraction);
            for (int i = 0; i < 14; i++) {
                double angle = tick * (0.09D + 0.16D * fraction)
                        + i * Math.PI * 2.0D / 14.0D;
                double yy = y + Math.sin(angle * 2.0D + tick * 0.07D)
                        * (2.1D - 1.25D * fraction);
                level.sendParticles(CHARGE_DUST,
                        x + Math.cos(angle) * radius, yy, z + Math.sin(angle) * radius,
                        1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        if (tick % 6 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    5 + tick / 6, 2.2D - fraction, 1.8D - fraction,
                    2.2D - fraction, 0.055D + 0.045D * fraction);
        }
        if (tick == 60 || tick == 120 || tick == 170) {
            level.playSound(null, x, y, z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                    1.0F + tick / 200.0F, 0.46F + tick / 300.0F);
        }
        if (tick == duration - 5) {
            level.playSound(null, x, y, z,
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.0F, 1.5F);
        }
    }

    /** A single server-side blast. No terrain griefing, clone friendly fire, or dragon sound. */
    public static void detonate(ServerLevel level, ShenronBossEntity boss) {
        double x = boss.getX();
        double y = boss.getY() + boss.getBbHeight() * 0.55D;
        double z = boss.getZ();
        Vec3 center = new Vec3(x, y, z);
        // The explosion starts at Shenron, then damages distant targets ONLY
        // when its visible wavefront reaches them over the next two seconds.
        applyDamageBand(level, boss, center, 0.0D, INITIAL_SHOCKWAVE_RADIUS);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(ParticleTypes.FLASH, x, y, z,
                3, 0.15D, 0.15D, 0.15D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                190, 3.0D, 2.5D, 3.0D, 0.27D);
        level.playSound(null, x, y, z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 5.0F, 0.67F);
    }

    /** A travelling radial shockwave, not one instantaneous 64-block damage scan. */
    public static void tickShockwave(ServerLevel level, ShenronBossEntity boss,
                                     double x, double startY, double z,
                                     int waveTick, int duration) {
        if (waveTick < 1 || waveTick > duration) return;
        Vec3 center = new Vec3(x, startY + boss.getBbHeight() * 0.55D, z);
        double spread = FINAL_BLAST_RADIUS - INITIAL_SHOCKWAVE_RADIUS;
        double inner = INITIAL_SHOCKWAVE_RADIUS
                + spread * (waveTick - 1.0D) / duration;
        double outer = INITIAL_SHOCKWAVE_RADIUS
                + spread * waveTick / duration;
        applyDamageBand(level, boss, center, inner, outer);

        // Scale the sample density with circumference. Nearby rings stay cheap,
        // while the sixty-four-block perimeter still reads as a continuous arc.
        int segments = Math.min(72, Math.max(24, (int) Math.ceil(outer * 1.1D)));
        for (int i = 0; i < segments; i++) {
            double angle = i * Math.PI * 2.0D / segments + waveTick * 0.035D;
            double xx = x + Math.cos(angle) * outer;
            double zz = z + Math.sin(angle) * outer;
            level.sendParticles(CHARGE_DUST, xx, center.y - 0.55D, zz,
                    3, 0.85D, 0.5D, 0.85D, 0.02D);
            if ((i + waveTick) % 6 == 0) {
                level.sendParticles(ParticleTypes.END_ROD,
                        xx, center.y + 0.25D, zz,
                        2, 0.48D, 0.75D, 0.48D, 0.03D);
            }
        }
    }

    private static void applyDamageBand(ServerLevel level, ShenronBossEntity boss,
                                        Vec3 center, double innerRadius,
                                        double outerRadius) {
        AABB area = new AABB(center, center).inflate(
                outerRadius, SHOCKWAVE_HALF_HEIGHT, outerRadius);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive() && entity != boss && !boss.isAlliedTo(entity)
                        && !(entity instanceof ShenronBossEntity other && other.isShadowClone())
                        && !(entity instanceof Player player
                            && (player.isCreative() || player.isSpectator())))) {
            Vec3 offset = victim.position().add(0.0D, victim.getBbHeight() * 0.5D, 0.0D)
                    .subtract(center);
            if (Math.abs(offset.y) > SHOCKWAVE_HALF_HEIGHT) continue;
            double horizontal = Math.hypot(offset.x, offset.z);
            if (horizontal < innerRadius || horizontal > outerRadius) continue;
            double proximity = 1.0D - horizontal / FINAL_BLAST_RADIUS;
            double amount = (2200.0D + victim.getMaxHealth() * 1.5D)
                    * (0.5D + 0.5D * proximity)
                    * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
            if (!Double.isFinite(amount) || amount <= 0.0D
                    || !boss.markDeathShockwaveHit(victim.getUUID())) continue;
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss),
                    (float) Math.min(amount, Float.MAX_VALUE));
            Vec3 away = new Vec3(offset.x, 0.0D, offset.z).normalize();
            victim.push(away.x * (2.2D + 1.5D * proximity),
                    0.8D + 0.35D * proximity,
                    away.z * (2.2D + 1.5D * proximity));
            victim.hurtMarked = true;
        }
    }

    public static void onStart(ServerLevel level, ShenronBossEntity boss) {
        double y = boss.getY() + boss.getBbHeight() * 0.55D;
        // This immediately follows the damaging blast: do not play a second explosion.
        level.sendParticles(ParticleTypes.END_ROD, boss.getX(), y, boss.getZ(),
                16, 0.5D, 0.6D, 0.5D, 0.025D);
    }

    public static void tick(ServerLevel level, ShenronBossEntity boss, int deathTick) {
        if (deathTick < 1 || deathTick > 400) return;
        double x = boss.getX();
        // After the 110-tick fall the torso is horizontal and centered on
        // entity X/Y/Z, not at 55% of the standing entity height.
        double y = boss.getY();
        double z = boss.getZ();

        // 0-5.5s: recoil first, then an anatomically controlled back fall.
        if (deathTick == 5 || deathTick == 30 || deathTick == 75) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y + (deathTick < 75 ? 1.05D : 0.48D), z,
                    deathTick == 5 ? 18 : 8,
                    0.45D, 0.42D, 0.45D, 0.025D);
        }
        if (deathTick == 36) {
            level.playSound(null, x, y, z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                    0.75F, 0.46F);
        }

        // The body lands gently; the 2.5-second stillness that follows makes
        // the levitation feel intentional, instead of a continuous snap.
        if (deathTick == 110) {
            BlockPos below = boss.blockPosition().below();
            if (!level.getBlockState(below).isAir()) {
                level.sendParticles(ParticleTypes.CLOUD,
                        x, boss.getY() + 0.2D, z,
                        24, 0.9D, 0.18D, 0.9D, 0.035D);
                level.playSound(null, x, boss.getY(), z,
                        SoundEvents.ANVIL_LAND, SoundSource.HOSTILE,
                        0.9F, 0.6F);
            } else {
                // A boss defeated far above ground settles into a spectral
                // floating pose instead of making a false ground-impact sound.
                level.sendParticles(ParticleTypes.END_ROD,
                        x, y + 0.2D, z, 24, 0.9D, 0.35D, 0.9D, 0.035D);
            }
        }

        if (deathTick == 145) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y + 0.2D, z, 20, 1.1D, 0.2D, 1.1D, 0.035D);
        }
        // 8-15 seconds: the actual entity rises while prone. These sparse
        // particles follow entity.getY() every frame; they never remain at
        // the old ground coordinates or create a second fake armor body.
        if (deathTick > 160 && deathTick < 300 && deathTick % 15 == 0) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y + 0.22D, z,
                    7, 0.62D, 0.32D, 0.62D, 0.014D);
        }
        if (deathTick == 170) {
            level.playSound(null, x, y, z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE,
                    0.95F, 0.82F);
        }
        // At tick 300 the body reaches its highest point. Silver dragon-style
        // light rays appear here, but NEVER the dragon death audio event.
        if (deathTick == 300) {
            level.playSound(null, x, y, z,
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE,
                    1.4F, 0.55F);
        }
        if (deathTick >= 315 && deathTick % (deathTick < 360 ? 9 : 4) == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    deathTick < 360 ? 1 : 2,
                    0.65D, boss.getBbHeight() * 0.48D, 0.65D, 0.02D);
        }
        if (deathTick >= 320 && deathTick % 10 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    12, 0.75D, 0.8D, 0.75D, 0.045D);
        }
        if (deathTick == 400) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.sendParticles(ParticleTypes.FLASH, x, y, z,
                    2, 0.2D, 0.2D, 0.2D, 0.0D);
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    12, 2.2D, 1.8D, 2.2D, 0.12D);
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    160, 2.4D, 2.1D, 2.4D, 0.22D);
            level.sendParticles(ParticleTypes.FIREWORK, x, y, z,
                    60, 1.5D, 1.4D, 1.5D, 0.24D);
            level.playSound(null, x, y, z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE,
                    4.3F, 0.83F);
        }
    }

    /** Bright airborne showers accompany all fifty physical XP bursts. */
    public static void spawnRewardBurst(ServerLevel level, double x, double y,
                                        double z, int wave) {
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                wave == 0 ? 100 : 26,
                2.0D, 1.6D, 2.0D, 0.18D);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z,
                wave == 0 ? 45 : 8,
                1.2D, 1.0D, 1.2D, 0.17D);
        // A small cloud of vanilla green/gold totem specks supplements the
        // real XP orb renderer, at much lower network and entity cost.
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z,
                wave == 0 ? 36 : 6,
                1.4D, 1.1D, 1.4D, 0.12D);
        if (wave % 5 == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    4, 1.1D, 1.1D, 1.1D, 0.05D);
        }
        if (wave == 0) {
            level.sendParticles(ParticleTypes.FLASH, x, y, z,
                    2, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }
}
