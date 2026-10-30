package com.bich.shenron.entity;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3f;

/**
 * Server-authoritative VFX for Shenron's 20-second death scene.
 *
 * <p>Only vanilla particles and sounds are used, so clients do not need a
 * second particle registration or an extra asset dependency.</p>
 */
public final class ShenronDeathCinematic {
    private static final double TAU = Math.PI * 2.0D;
    private static final DustParticleOptions PURE_WHITE =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.75F);
    private static final DustParticleOptions SILVER =
            new DustParticleOptions(new Vector3f(0.72F, 0.82F, 0.96F), 1.35F);
    private static final DustParticleOptions PALE_SILVER =
            new DustParticleOptions(new Vector3f(0.88F, 0.93F, 1.0F), 0.9F);

    private ShenronDeathCinematic() {
    }

    public static void onStart(ServerLevel level, ShenronBossEntity boss) {
        double centerY = centerY(boss);
        level.sendParticles(ParticleTypes.POOF,
                boss.getX(), centerY, boss.getZ(),
                34, 0.8D, 1.0D, 0.8D, 0.035D);
        level.sendParticles(PURE_WHITE,
                boss.getX(), centerY, boss.getZ(),
                70, 0.75D, 1.05D, 0.75D, 0.08D);
        level.sendParticles(ParticleTypes.FLASH,
                boss.getX(), centerY, boss.getZ(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE,
                1.8F, 0.48F);
    }

    public static void tick(ServerLevel level, ShenronBossEntity boss, int tick) {
        if (tick <= 40) {
            recoilAfterglow(level, boss, tick);
        } else if (tick <= 100) {
            crackingArmor(level, boss, tick);
        } else if (tick <= 160) {
            ventEnergy(level, boss, tick);
        } else if (tick <= 260) {
            ascendThroughLight(level, boss, tick);
        } else if (tick <= 340) {
            disintegrate(level, boss, tick);
        } else if (tick <= 380) {
            condenseSoulOrb(level, boss, tick);
        } else {
            finalAfterglow(level, boss, tick);
        }
        if (tick >= 101 && tick <= 340) {
            escapingSpirits(level, boss, tick);
        }
    }

    /** Two silver-white soul spirals rising from the body to the air. */
    private static void escapingSpirits(ServerLevel level, ShenronBossEntity boss, int tick) {
        if ((tick & 1) != 0) return;
        for (int strand = 0; strand < 2; strand++) {
            for (int point = 0; point < 14; point++) {
                double angle = tick * 0.09D + point * 0.38D + strand * Math.PI;
                double radius = 0.65D + 0.32D * Math.sin(point * 0.28D + tick * 0.035D);
                double y = boss.getY() + (point / 13.0D) * (boss.getBbHeight() + 1.65D);
                double x = boss.getX() + Math.cos(angle) * radius;
                double z = boss.getZ() + Math.sin(angle) * radius;
                level.sendParticles((point & 1) == 0 ? PURE_WHITE : SILVER,
                        x, y, z, 1, 0.02D, 0.055D, 0.02D, 0.012D);
            }
        }
    }

    private static void recoilAfterglow(ServerLevel level,
                                        ShenronBossEntity boss,
                                        int tick) {
        if ((tick & 1) != 0) return;
        double fade = 1.0D - tick / 40.0D;
        level.sendParticles(ParticleTypes.CLOUD,
                boss.getX(), centerY(boss), boss.getZ(),
                2 + (int) (fade * 4.0D),
                0.5D, 0.75D, 0.5D, 0.01D);
        level.sendParticles(PALE_SILVER,
                boss.getX(), centerY(boss), boss.getZ(),
                3, 0.62D, 0.9D, 0.62D, 0.015D);
    }

    private static void crackingArmor(ServerLevel level,
                                       ShenronBossEntity boss,
                                       int tick) {
        double centerY = centerY(boss);
        if (tick == 41 || tick == 56 || tick == 71 || tick == 86) {
            // Chest first, then both shoulders, then arms, finally the full shell.
            int stage = tick == 41 ? 0 : tick == 56 ? 1 : tick == 71 ? 2 : 3;
            double horizontal = stage == 0 ? 0.0D
                    : stage == 1 ? 0.56D : stage == 2 ? 0.92D : 0.45D;
            double height = stage == 0 ? 0.62D
                    : stage == 1 ? 0.83D : stage == 2 ? 0.55D : 0.40D;
            double facing = Math.toRadians(boss.getYRot());
            for (int side = stage == 0 ? 0 : -1; side <= 1; side += stage == 0 ? 2 : 2) {
                double x = boss.getX() + Math.cos(facing) * horizontal * side;
                double y = boss.getY() + boss.getBbHeight() * height;
                double z = boss.getZ() + Math.sin(facing) * horizontal * side;
                level.sendParticles(PURE_WHITE, x, y, z,
                        64, 0.20D, 0.22D, 0.20D, 0.08D);
                level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                        30, 0.17D, 0.20D, 0.17D, 0.12D);
            }
            if (stage == 3) {
                level.sendParticles(SILVER, boss.getX(), centerY, boss.getZ(),
                        125, 0.9D, 1.1D, 0.9D, 0.16D);
            }
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE,
                    1.1F, 0.48F + stage * 0.16F);
        }
        if (tick == 86) {
            level.sendParticles(PURE_WHITE,
                    boss.getX(), centerY, boss.getZ(),
                    110, 0.8D, 1.15D, 0.8D, 0.14D);
            level.sendParticles(ParticleTypes.END_ROD,
                    boss.getX(), centerY, boss.getZ(),
                    55, 0.72D, 1.0D, 0.72D, 0.10D);
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE,
                    1.8F, 0.55F);
        }
        if ((tick & 1) == 0) {
            double pulse = 0.35D + 0.25D * Math.sin(tick * 0.48D);
            level.sendParticles((tick % 4 == 0) ? PURE_WHITE : SILVER,
                    boss.getX(), centerY, boss.getZ(),
                    7, 0.72D, 1.05D, 0.72D, Math.max(0.01D, pulse * 0.045D));
        }
        if (tick % 15 == 0) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE,
                    0.75F, 0.58F + tick / 260.0F);
        }
    }

    private static void ventEnergy(ServerLevel level,
                                   ShenronBossEntity boss,
                                   int tick) {
        double centerY = centerY(boss);
        if (tick == 101) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE,
                    1.65F, 0.52F);
        }
        int count = 5 + (tick - 100) / 8;
        level.sendParticles(ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                count, 0.75D, 1.15D, 0.75D, 0.065D);
        if ((tick & 1) == 0) {
            double radius = 1.15D + (tick - 100) * 0.012D;
            for (int i = 0; i < 8; i++) {
                double angle = i * TAU / 8.0D + tick * 0.12D;
                double x = boss.getX() + Math.cos(angle) * radius;
                double z = boss.getZ() + Math.sin(angle) * radius;
                double y = boss.getY() + 0.2D + i * boss.getBbHeight() / 8.0D;
                level.sendParticles(SILVER, x, y, z,
                        0,
                        (boss.getX() - x) * 0.08D,
                        (centerY - y) * 0.08D,
                        (boss.getZ() - z) * 0.08D,
                        1.0D);
            }
        }
    }

    private static void ascendThroughLight(ServerLevel level,
                                           ShenronBossEntity boss,
                                           int tick) {
        if (tick == 161) {
            level.sendParticles(ParticleTypes.FLASH,
                    boss.getX(), centerY(boss), boss.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE,
                    1.6F, 0.45F);
        }
        // The model reaches its final height at tick 220, then holds for 2s
        // while light shafts continue passing through the motionless figure.
        if (tick == 220) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE,
                    1.3F, 0.55F);
        }
        if ((tick & 1) != 0) return;

        double centerY = centerY(boss);
        for (int beam = 0; beam < 12; beam++) {
            double angle = beam * TAU / 12.0D + tick * 0.045D;
            double radius = 0.45D + (beam % 4) * 0.38D;
            double x = boss.getX() + Math.cos(angle) * radius;
            double z = boss.getZ() + Math.sin(angle) * radius;
            level.sendParticles((beam & 1) == 0 ? PURE_WHITE : SILVER,
                    x, centerY - 2.8D, z,
                    0, 0.0D, 0.30D + (beam % 3) * 0.035D, 0.0D, 1.0D);
        }
        level.sendParticles(ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                16, 1.0D, 1.45D, 1.0D, 0.085D);
        // Dense white-silver rays truly intersect the model, Dragon-death style.
        // Their endpoints rotate around the boss while the body ascends.
        for (int ray = 0; ray < 8; ray++) {
            double azimuth = ray * TAU / 8.0D + tick * 0.065D;
            double dx = Math.cos(azimuth);
            double dz = Math.sin(azimuth);
            for (int segment = 0; segment < 9; segment++) {
                double t = segment / 8.0D;
                double cross = -2.1D + 4.2D * t;
                double height = centerY - 1.3D + 2.6D * t;
                level.sendParticles((ray & 1) == 0 ? PURE_WHITE : PALE_SILVER,
                        boss.getX() + dx * cross, height,
                        boss.getZ() + dz * cross, 1,
                        0.012D, 0.012D, 0.012D, 0.005D);
            }
        }
        if (tick % 10 == 0) {
            level.sendParticles(ParticleTypes.FLASH,
                    boss.getX(), centerY, boss.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void disintegrate(ServerLevel level,
                                     ShenronBossEntity boss,
                                     int tick) {
        double progress = (tick - 260) / 80.0D;
        double centerY = centerY(boss);
        double spread = 0.55D + progress * 1.35D;
        int dustCount = 14 + (int) (progress * 30.0D);

        level.sendParticles((tick & 1) == 0 ? PURE_WHITE : SILVER,
                boss.getX(), centerY, boss.getZ(),
                dustCount, spread, 1.15D, spread, 0.075D + progress * 0.12D);
        level.sendParticles(ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                7 + (int) (progress * 16.0D),
                spread * 0.8D, 1.1D, spread * 0.8D,
                0.06D + progress * 0.11D);
        level.sendParticles(ParticleTypes.FIREWORK,
                boss.getX(), centerY, boss.getZ(),
                3 + (int) (progress * 6.0D),
                spread * 0.65D, 0.95D, spread * 0.65D,
                0.035D + progress * 0.055D);

        // Silhouette breaks in anatomical order: hands -> legs -> head -> torso.
        // These are offset bursts, not a single generic cloud at the boss center.
        if (tick == 274 || tick == 294 || tick == 316 || tick == 333) {
            double limbHeight = switch (tick) {
                case 274 -> boss.getBbHeight() * 0.67D;
                case 294 -> boss.getBbHeight() * 0.24D;
                case 316 -> boss.getBbHeight() * 0.91D;
                default -> boss.getBbHeight() * 0.54D;
            };
            double limbRadius = tick == 274 ? 0.95D : 0.36D;
            for (int side = -1; side <= 1; side += 2) {
                double pointX = boss.getX() + side * limbRadius;
                level.sendParticles(PURE_WHITE,
                        pointX, boss.getY() + limbHeight, boss.getZ(),
                        145, 0.30D, 0.42D, 0.36D, 0.22D);
                level.sendParticles(ParticleTypes.END_ROD,
                        pointX, boss.getY() + limbHeight, boss.getZ(),
                        50, 0.22D, 0.24D, 0.22D, 0.13D);
            }
        }

        if (tick == 300 || tick == 320 || tick == 339) {
            level.sendParticles(ParticleTypes.FLASH,
                    boss.getX(), centerY, boss.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE,
                    1.1F, 0.85F + (tick - 260) / 160.0F);
        }
    }

    private static void condenseSoulOrb(ServerLevel level,
                                        ShenronBossEntity boss,
                                        int tick) {
        double progress = (tick - 340) / 40.0D;
        double centerY = centerY(boss);
        double radius = 2.8D * (1.0D - progress) + 0.22D;

        for (int i = 0; i < 18; i++) {
            double angle = i * TAU / 18.0D + tick * 0.19D;
            double yAngle = (i * 0.73D + tick * 0.11D);
            double x = boss.getX() + Math.cos(angle) * Math.cos(yAngle) * radius;
            double y = centerY + Math.sin(yAngle) * radius;
            double z = boss.getZ() + Math.sin(angle) * Math.cos(yAngle) * radius;
            level.sendParticles((i & 1) == 0 ? PURE_WHITE : SILVER,
                    x, y, z,
                    0,
                    (boss.getX() - x) * 0.15D,
                    (centerY - y) * 0.15D,
                    (boss.getZ() - z) * 0.15D,
                    1.0D);
        }
        level.sendParticles(ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                8, radius * 0.28D, radius * 0.28D, radius * 0.28D, 0.025D);
        // The independent GeckoLib orb mesh renders the solid core; these
        // sparks tighten in synchronized circles around that core.
        level.sendParticles(PURE_WHITE,
                boss.getX(), centerY, boss.getZ(),
                14, Math.max(0.07D, radius * 0.17D),
                Math.max(0.07D, radius * 0.17D),
                Math.max(0.07D, radius * 0.17D), 0.025D);
        if (tick == 360 || tick == 376) {
            level.sendParticles(ParticleTypes.FLASH,
                    boss.getX(), centerY, boss.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (tick % 8 == 0) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE,
                    0.65F, 0.72F + (float) progress * 0.85F);
        }
    }

    private static void finalAfterglow(ServerLevel level,
                                       ShenronBossEntity boss,
                                       int tick) {
        double centerY = centerY(boss);
        if (tick == 381) {
            level.sendParticles(ParticleTypes.FLASH,
                    boss.getX(), centerY, boss.getZ(),
                    4, 0.08D, 0.08D, 0.08D, 0.0D);
            level.sendParticles(ParticleTypes.EXPLOSION,
                    boss.getX(), centerY, boss.getZ(),
                    8, 0.7D, 0.7D, 0.7D, 0.02D);
            level.sendParticles(PURE_WHITE,
                    boss.getX(), centerY, boss.getZ(),
                    240, 2.5D, 2.5D, 2.5D, 0.28D);
            level.sendParticles(ParticleTypes.END_ROD,
                    boss.getX(), centerY, boss.getZ(),
                    180, 2.2D, 2.2D, 2.2D, 0.24D);
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                    2.0F, 0.74F);
        }
        if ((tick & 1) == 0) {
            double fade = Math.max(0.0D, (400 - tick) / 20.0D);
            level.sendParticles(PALE_SILVER,
                    boss.getX(), centerY, boss.getZ(),
                    2 + (int) (fade * 7.0D),
                    1.7D * fade, 1.7D * fade, 1.7D * fade,
                    0.025D);
        }
    }

    private static double centerY(ShenronBossEntity boss) {
        return boss.getY() + boss.getBbHeight() * 0.56D;
    }

    /** Ground-centered halo synchronized with each server-authoritative XP wave. */
    public static void spawnRewardRing(ServerLevel level, double x, double y,
                                       double z, int wave) {
        if (wave == 0) {
            // The last core of the Void shatters in a brilliant white-silver
            // flash just before the first XP shower. All visuals are particles:
            // no damaging explosion, screen lock, or block destruction.
            level.sendParticles(ParticleTypes.FLASH, x, y + 2.1D, z,
                    5, 0.7D, 0.65D, 0.7D, 0.0D);
            level.sendParticles(ParticleTypes.END_ROD, x, y + 1.5D, z,
                    160, 2.4D, 2.1D, 2.4D, 0.22D);
            level.sendParticles(PURE_WHITE, x, y + 1.2D, z,
                    170, 2.8D, 1.9D, 2.8D, 0.22D);
            level.sendParticles(ParticleTypes.FIREWORK, x, y + 1.2D, z,
                    55, 1.4D, 1.4D, 1.4D, 0.16D);
            level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.HOSTILE, 2.0F, 1.32F);
        }
        double radius = 1.9D + wave * 0.12D;
        for (int i = 0; i < 72; i++) {
            double angle = TAU * i / 72.0D + wave * 0.25D;
            level.sendParticles(i % 3 == 0 ? PURE_WHITE : SILVER,
                    x + Math.cos(angle) * radius,
                    y + 0.16D + Math.sin(angle * 3.0D) * 0.08D,
                    z + Math.sin(angle) * radius,
                    1, 0.0D, 0.08D, 0.0D, 0.008D);
        }
        if (wave == 4 || wave == 9) {
            level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.HOSTILE, 1.2F, wave == 4 ? 0.95F : 1.25F);
        }
    }
}
