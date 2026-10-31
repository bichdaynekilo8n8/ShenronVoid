package com.bich.shenron.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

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
    private ShenronDeathCinematic() {
    }

    public static void onStart(ServerLevel level, ShenronBossEntity boss) {
        double y = boss.getY() + boss.getBbHeight() * 0.55D;
        level.sendParticles(ParticleTypes.EXPLOSION, boss.getX(), y, boss.getZ(),
                3, 0.35D, 0.6D, 0.35D, 0.01D);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.4F, 0.68F);
    }

    public static void tick(ServerLevel level, ShenronBossEntity boss, int deathTick) {
        if (deathTick < 1 || deathTick > 400) return;
        double x = boss.getX();
        // After the 70-tick fall the torso is horizontal and centered on
        // entity X/Y/Z, not at 55% of the standing entity height.
        double y = boss.getY();
        double z = boss.getZ();

        // 0-3.5 seconds: tiny silver shocks travel through the SKIN model,
        // while the knees buckle and the arms reach out to break the fall.
        if (deathTick == 5 || deathTick == 20 || deathTick == 45) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y + (deathTick < 45 ? 1.05D : 0.48D), z,
                    deathTick == 5 ? 18 : 8,
                    0.45D, 0.42D, 0.45D, 0.025D);
        }
        if (deathTick == 36) {
            level.playSound(null, x, y, z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                    0.75F, 0.46F);
        }

        // The fatal blow causes a slow fall; its landing is soft and grounded.
        if (deathTick == 70) {
            level.sendParticles(ParticleTypes.CLOUD,
                    x, boss.getY() + 0.2D, z,
                    24, 0.9D, 0.18D, 0.9D, 0.035D);
            level.playSound(null, x, boss.getY(), z,
                    SoundEvents.ANVIL_LAND, SoundSource.HOSTILE,
                    0.9F, 0.6F);
        }

        // 3.5-12 seconds: the actual entity rises while prone. These sparse
        // particles follow entity.getY() every frame; they never remain at
        // the old ground coordinates or create a second fake armor body.
        if (deathTick > 70 && deathTick < 240 && deathTick % 15 == 0) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y + 0.22D, z,
                    7, 0.62D, 0.32D, 0.62D, 0.014D);
        }
        if (deathTick == 155) {
            level.playSound(null, x, y, z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE,
                    0.95F, 0.82F);
        }
        // At tick 240 the floating body reaches its highest point.
        // Only then do the Ender Dragon-style explosions and rays appear.
        if (deathTick == 240) {
            level.playSound(null, x, y, z,
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE,
                    1.4F, 0.55F);
        }
        if (deathTick >= 255 && deathTick % (deathTick < 340 ? 9 : 4) == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    deathTick < 340 ? 1 : 2,
                    0.65D, boss.getBbHeight() * 0.48D, 0.65D, 0.02D);
        }
        if (deathTick >= 280 && deathTick % 10 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    12, 0.75D, 0.8D, 0.75D, 0.045D);
        }
        if (deathTick == 400) {
            level.sendParticles(ParticleTypes.FLASH, x, y, z,
                    2, 0.2D, 0.2D, 0.2D, 0.0D);
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    12, 2.2D, 1.8D, 2.2D, 0.12D);
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    160, 2.4D, 2.1D, 2.4D, 0.22D);
            level.sendParticles(ParticleTypes.FIREWORK, x, y, z,
                    60, 1.5D, 1.4D, 1.5D, 0.24D);
            level.playSound(null, x, y, z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                    1.8F, 0.72F);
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
