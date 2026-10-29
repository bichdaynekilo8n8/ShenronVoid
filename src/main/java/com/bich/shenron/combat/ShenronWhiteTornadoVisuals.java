package com.bich.shenron.combat;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Original white/silver cyclone for Shenron's persistent Phase 3 tornado field.
 * Uses built-in particles: no Cataclysm assets, client-only classes or extra
 * mod dependencies are needed. ServerLevel distributes the effects to clients.
 */
public final class ShenronWhiteTornadoVisuals {
    private static final double TAU = Math.PI * 2.0D;
    private static final DustParticleOptions WHITE_MIST =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.45F);
    private static final DustParticleOptions WHITE_SPARK =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 0.85F);

    private ShenronWhiteTornadoVisuals() {
    }

    public static void emit(ServerLevel level, Vec3 center, int age, int remaining,
                            double visualOffset) {
        if (age < 0 || remaining <= 0 || (age & 1) != 0) return;

        // Visually form and dissolve the funnel without changing skill timing.
        double grow = Math.min(1.0D, (age + 2.0D) / 20.0D);
        double shrink = Math.min(1.0D, remaining / 16.0D);
        double scale = Math.max(0.05D, Math.min(grow, shrink));
        double spin = age * 0.34D + visualOffset;

        // Three staggered helices give the storm a continuous, conical body.
        // A narrow base grows wider above the player's head, up to ~3 blocks.
        for (int layer = 0; layer < 11; layer++) {
            double height = 0.3D + layer * 0.82D;
            double radius = (0.52D + layer * 0.245D) * scale;
            for (int strand = 0; strand < 3; strand++) {
                double angle = spin + layer * 0.64D + strand * TAU / 3.0D;
                double ripple = 0.09D * Math.sin(spin * 0.65D + layer + strand * 2.0D);
                double x = center.x + Math.cos(angle) * (radius + ripple);
                double y = center.y + height;
                double z = center.z + Math.sin(angle) * (radius + ripple);

                // White body, rotating in overlapping ribbons; no colored smoke.
                level.sendParticles(ParticleTypes.CLOUD, x, y, z,
                        1, 0.075D, 0.10D, 0.075D, 0.0D);
                if ((layer + strand + age / 2) % 3 == 0) {
                    level.sendParticles(WHITE_MIST, x, y + 0.07D, z,
                            1, 0.04D, 0.06D, 0.04D, 0.0D);
                }
                // Sparingly placed emissive particles brighten the silhouette.
                if (layer >= 4 && (layer + strand + age / 2) % 7 == 0) {
                    level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                            1, 0.02D, 0.08D, 0.02D, 0.0D);
                }
            }
        }

        // A revolving ground skirt makes the vortex feel rooted in the arena.
        if (age % 6 == 0) {
            for (int i = 0; i < 8; i++) {
                double angle = spin * 0.8D + i * TAU / 8.0D;
                double radius = 1.15D * scale;
                level.sendParticles(ParticleTypes.CLOUD,
                        center.x + Math.cos(angle) * radius, center.y + 0.18D,
                        center.z + Math.sin(angle) * radius,
                        1, 0.11D, 0.03D, 0.11D, 0.0D);
            }
        }

        // White dust in the eye and small flashes near the top complete the VFX.
        level.sendParticles(WHITE_SPARK, center.x, center.y + 1.1D, center.z,
                2, 0.28D * scale, 0.52D, 0.28D * scale, 0.0D);
        if (age % 8 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + 8.45D,
                    center.z, 3, 0.95D * scale, 0.16D, 0.95D * scale, 0.0D);
        }
    }
}
