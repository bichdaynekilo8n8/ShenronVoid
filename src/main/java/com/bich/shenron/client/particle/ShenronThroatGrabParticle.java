package com.bich.shenron.client.particle;

import com.bich.shenron.particle.ThroatGrabOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;

/** Compatibility particle ID. Native skill visuals use Photon and server receipts. */
public final class ShenronThroatGrabParticle {
    private ShenronThroatGrabParticle() {}

    public static final class Factory implements ParticleProvider<ThroatGrabOptions> {
        public Factory(SpriteSet sprites) {}

        @Override
        public Particle createParticle(ThroatGrabOptions options, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return null;
        }
    }
}
