package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeteorRenderer;
import com.bich.shenron.particle.DarkMeteorOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.world.phys.Vec3;

/** Routes the existing wire format to the shared meteor renderer. */
public final class ShenronDarkMeteorParticle {
    private ShenronDarkMeteorParticle() {}

    public static final class Factory implements ParticleProvider<DarkMeteorOptions> {
        public Factory(SpriteSet ignored) {}

        @Override
        public Particle createParticle(DarkMeteorOptions cue, ClientLevel level, double x, double y, double z,
                                       double xd, double yd, double zd) {
            SkillMeteorRenderer.accept(level, cue, new Vec3(x, y, z));
            return null;
        }
    }
}
