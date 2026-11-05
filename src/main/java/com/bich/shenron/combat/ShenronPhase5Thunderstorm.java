package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** Phase-5 skill 24: ten target-tracking, magic-only thunder strikes. */
public final class ShenronPhase5Thunderstorm {
    public static final int CAST_TICKS = 68;
    private static final int FIRST_STRIKE_TICK = 8;
    private static final int STRIKE_INTERVAL = 6;
    private static final int STRIKE_COUNT = 10;
    private static final DustParticleOptions CHARGE_DUST =
            new DustParticleOptions(new Vector3f(0.53F, 0.37F, 1.0F), 1.35F);
    private static final DustParticleOptions BOLT_DUST =
            new DustParticleOptions(new Vector3f(0.67F, 0.87F, 1.0F), 1.15F);

    private ShenronPhase5Thunderstorm() { }

    /** Elapsed time belongs to the active Goal, so no extra ticking entity is needed. */
    public static void tick(ServerLevel level, ShenronBossEntity caster,
                            LivingEntity lockedTarget, int elapsed) {
        if (!caster.canUseFullPhase5Skills() || !caster.isAlive()) return;

        if (elapsed < FIRST_STRIKE_TICK && (elapsed & 1) == 0) {
            level.sendParticles(CHARGE_DUST,
                    caster.getX(), caster.getEyeY() - 0.2D, caster.getZ(),
                    16, 0.9D, 0.75D, 0.9D, 0.025D);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    caster.getX(), caster.getEyeY(), caster.getZ(),
                    8, 0.65D, 0.55D, 0.65D, 0.018D);
        }

        if (elapsed < FIRST_STRIKE_TICK
                || elapsed >= FIRST_STRIKE_TICK + STRIKE_COUNT * STRIKE_INTERVAL
                || (elapsed - FIRST_STRIKE_TICK) % STRIKE_INTERVAL != 0
                || lockedTarget == null || !caster.isValidCombatTarget(lockedTarget)) return;

        // Resolve the target's current position for EACH strike. No splash damage,
        // weather change, block fire, or vanilla lightning entity side effects.
        double x = lockedTarget.getX();
        double z = lockedTarget.getZ();
        double y = lockedTarget.getY() + lockedTarget.getBbHeight() * 0.5D;
        renderBolt(level, x, y, z);
        level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_IMPACT,
                SoundSource.HOSTILE, 0.72F, 1.22F + caster.getRandom().nextFloat() * 0.34F);
        ShenronCombatDamage.hitThunderstorm(caster, lockedTarget);
    }

    private static void renderBolt(ServerLevel level, double x, double y, double z) {
        // Jagged sky-to-target electric column, visually synchronized to damage.
        // No LightningBolt entity: visual-only bolts can still interact with rods.
        double driftX = 0.0D;
        double driftZ = 0.0D;
        for (int i = 0; i <= 18; i++) {
            double progress = i / 18.0D;
            double h = y + (1.0D - progress) * 13.0D;
            if (i > 0 && i < 18) {
                driftX = (level.random.nextDouble() - 0.5D) * 0.90D;
                driftZ = (level.random.nextDouble() - 0.5D) * 0.90D;
            } else {
                driftX = 0.0D;
                driftZ = 0.0D;
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    x + driftX, h, z + driftZ, 3,
                    0.11D, 0.22D, 0.11D, 0.012D);
            if ((i & 1) == 0) {
                level.sendParticles(BOLT_DUST, x + driftX, h, z + driftZ,
                        2, 0.09D, 0.17D, 0.09D, 0.008D);
            }
        }
        level.sendParticles(ParticleTypes.FLASH, x, y, z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                15, 0.48D, 0.60D, 0.48D, 0.075D);
    }
}
