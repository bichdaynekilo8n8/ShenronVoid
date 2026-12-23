package com.bich.shenron.client.particle;

import com.bich.shenron.particle.ShenronHealOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;

/** Retains the particle ID while heal presentation is driven by authenticated cast and HP data. */
public final class ShenronHealParticle {
    private ShenronHealParticle() {}

    public static final class Factory implements ParticleProvider<ShenronHealOptions> {
        public Factory(SpriteSet sprites) {}

        @Override
        public Particle createParticle(ShenronHealOptions options, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return null;
        }
    }
}
