package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.layer.InheritedSlashVfx;
import com.bich.shenron.particle.AbyssSlashOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.world.phys.Vec3;

/** Keeps the registered particle ID usable by resource packs and particle commands. */
public final class AbyssSlashParticle {
    private AbyssSlashParticle() {}

    public static final class Factory implements ParticleProvider<AbyssSlashOptions> {
        public Factory(SpriteSet sprites) {}

        @Override
        public Particle createParticle(AbyssSlashOptions options, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            InheritedSlashVfx.legacy(level, options, new Vec3(x, y, z));
            return null;
        }
    }
}
