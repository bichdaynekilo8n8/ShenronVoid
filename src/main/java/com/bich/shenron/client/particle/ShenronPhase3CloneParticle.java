package com.bich.shenron.client.particle;

import com.bich.shenron.particle.Phase3CloneOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;

/** Compatibility particle ID. Native skill visuals use Photon and server receipts. */
public final class ShenronPhase3CloneParticle {
    private ShenronPhase3CloneParticle() {}

    public static final class Factory implements ParticleProvider<Phase3CloneOptions> {
        public Factory(SpriteSet sprites) {}

        @Override
        public Particle createParticle(Phase3CloneOptions options, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return null;
        }
    }
}
