package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

/**
 * Day 17 - FX only. Khong duoc sua sat thuong, Shield hay HP o class nay.
 * Particle va sound chi phat tu ServerLevel de cac player gan boss deu thay.
 */
public final class ShenronShieldEffects {
    private static final DustParticleOptions ARMOR_WHITE =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.35F);
    private static final DustParticleOptions ARMOR_SILVER =
            new DustParticleOptions(new Vector3f(0.72F, 0.78F, 0.86F), 1.0F);
    private static final DustParticleOptions BROKEN_WHITE =
            new DustParticleOptions(new Vector3f(0.62F, 0.66F, 0.72F), 0.85F);
    private static final DustParticleOptions IMPACT_WHITE =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.75F);
    private static final BlockParticleOption ARMOR_SHARD =
            new BlockParticleOption(ParticleTypes.BLOCK, Blocks.QUARTZ_BLOCK.defaultBlockState());

    private ShenronShieldEffects() {
    }

    /** Aura nhe moi 5 tick, khong phat moi tick de tranh lag. */
    public static void tickAura(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)
                || !boss.isAlive() || boss.tickCount % 5 != 0) {
            return;
        }

        double x = boss.getX();
        double y = boss.getY();
        double z = boss.getZ();
        double height = boss.getBbHeight();

        if (boss.hasShield()) {
            // Bon hat xoay quanh hitbox (khong phu thuoc model GeckoLib).
            double radius = Math.max(0.65D, boss.getBbWidth() * 0.52D);
            double angle = boss.tickCount * 0.15D;

            for (int i = 0; i < 4; i++) {
                double a = angle + i * Math.PI / 2.0D;
                double px = x + Math.cos(a) * radius;
                double pz = z + Math.sin(a) * radius;
                double py = y + height * (0.2D + i * 0.2D);

                level.sendParticles(
                        (i & 1) == 0 ? ARMOR_WHITE : ARMOR_SILVER,
                        px, py, pz,
                        1, 0.0D, 0.04D, 0.0D, 0.01D
                );
            }

            if (boss.tickCount % 20 == 0) {
                level.sendParticles(
                        ParticleTypes.END_ROD,
                        x, y + height * 0.5D, z,
                        3, radius * 0.6D, height * 0.3D, radius * 0.6D,
                        0.03D
                );
            }
        } else {
            // Trang thai vo giap van giu cung tong trang-xam, khong khoi den.
            level.sendParticles(
                    ParticleTypes.CLOUD,
                    x, y + height * 0.55D, z,
                    2, 0.35D, height * 0.3D, 0.35D, 0.012D
            );
            level.sendParticles(
                    BROKEN_WHITE,
                    x, y + height * 0.5D, z,
                    2, 0.4D, height * 0.25D, 0.4D, 0.015D
            );
        }
    }

    /** Moi lan Shield hap thu damage (goi qua cooldown 5 tick). */
    public static void onShieldHit(ShenronBossEntity boss, net.minecraft.world.phys.Vec3 source, float shieldDamage) {
        onShieldHit(boss, source, shieldDamage, false);
    }

    public static void onShieldHit(ShenronBossEntity boss, net.minecraft.world.phys.Vec3 source,
                                   float shieldDamage, boolean penetrated) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return;
        }

        double centerY = boss.getY() + boss.getBbHeight() * 0.55D;
        int particles = 5 + Math.min(8, Math.max(0, (int) (shieldDamage / 15.0F)));
        level.sendParticles(
                IMPACT_WHITE,
                boss.getX(), centerY, boss.getZ(),
                particles, 0.45D, 0.5D, 0.45D, 0.075D
        );
        level.sendParticles(
                ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                5, 0.3D, 0.35D, 0.3D, 0.07D
        );
        level.playSound(
                null,
                boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.AMETHYST_BLOCK_HIT,
                SoundSource.HOSTILE,
                0.9F, 0.65F
        );
    }

    /** Go i DUY NHAT khi Shield chuyen tu >0 xuong 0. */
    public static void onShieldBreak(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return;
        }

        double centerY = boss.getY() + boss.getBbHeight() * 0.5D;
        double radius = Math.max(0.7D, boss.getBbWidth() * 0.5D);
        level.sendParticles(
                IMPACT_WHITE,
                boss.getX(), centerY, boss.getZ(),
                60, radius, boss.getBbHeight() * 0.4D, radius, 0.14D
        );
        level.sendParticles(
                ARMOR_SILVER,
                boss.getX(), centerY, boss.getZ(),
                35, radius, boss.getBbHeight() * 0.4D, radius, 0.07D
        );
        level.sendParticles(
                ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                50, radius, boss.getBbHeight() * 0.45D, radius, 0.16D
        );
        level.sendParticles(
                ParticleTypes.POOF,
                boss.getX(), centerY, boss.getZ(),
                20, radius * 0.7D, boss.getBbHeight() * 0.3D, radius * 0.7D,
                0.055D
        );
        // Manh giap thach anh trang bay ra khi vo Shield (khong pha block).
        level.sendParticles(
                ARMOR_SHARD,
                boss.getX(), centerY, boss.getZ(),
                24, radius, boss.getBbHeight() * 0.35D, radius, 0.18D
        );
        level.playSound(
                null,
                boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.SHIELD_BREAK,
                SoundSource.HOSTILE,
                1.8F, 0.55F
        );
    }

    /** Khi Shield tu 0 duoc hoi day: mot luong nang luong bao phu boss. */
    public static void onShieldRegenerated(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return;
        }

        double centerY = boss.getY() + boss.getBbHeight() * 0.5D;
        double radius = Math.max(0.7D, boss.getBbWidth() * 0.5D);
        level.sendParticles(
                ARMOR_WHITE,
                boss.getX(), centerY, boss.getZ(),
                70, radius, boss.getBbHeight() * 0.45D, radius, 0.08D
        );
        level.sendParticles(
                ParticleTypes.END_ROD,
                boss.getX(), centerY, boss.getZ(),
                24, radius * 0.75D, boss.getBbHeight() * 0.4D, radius * 0.75D,
                0.045D
        );
        // Day18: 12 tia nang luong tinh huong tam ve Boss.
        double absorbRadius = radius * 2.8D;
        for (int i = 0; i < 12; i++) {
            double angle = i * (Math.PI * 2.0D / 12.0D);
            double px = boss.getX() + Math.cos(angle) * absorbRadius;
            double pz = boss.getZ() + Math.sin(angle) * absorbRadius;
            double py = boss.getY() + boss.getBbHeight() * (0.25D + (i % 4) * 0.18D);
            double vx = (boss.getX() - px) * 0.12D;
            double vy = (centerY - py) * 0.12D;
            double vz = (boss.getZ() - pz) * 0.12D;
            level.sendParticles(ARMOR_WHITE, px, py, pz, 0, vx, vy, vz, 1.0D);
        }
        level.playSound(
                null,
                boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE,
                1.25F, 0.72F
        );
    }
}
