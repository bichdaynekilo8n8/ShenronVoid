package com.bich.shenron.client.particle;

import com.bich.shenron.registry.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;

/** Local particles for the Reincarnated Wither. The caller supplies one velocity per tick. */
public final class WitherParticle extends TextureSheetParticle {
    private final boolean smoke;

    private WitherParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
                           SpriteSet sprites, boolean smoke) {
        super(level, x, y, z);
        this.smoke = smoke;
        hasPhysics = false;
        friction = 1;
        xd = dx;
        yd = dy;
        zd = dz;
        if (smoke) {
            scale(25);
            lifetime = 300 + random.nextInt(100);
            rCol = gCol = bCol = .75f;
            alpha = .25f;
        } else {
            lifetime = 5;
            quadSize = .1f;
            alpha = 0;
        }
        pickSprite(sprites);
    }

    @Override public void tick() {
        super.tick();
        if (smoke) {
            xd += (random.nextDouble() - .5) * .0004;
            zd += (random.nextDouble() - .5) * .0004;
            alpha = .25f * Math.clamp((lifetime - age) / 60f, 0, 1);
        } else alpha = age > 1 ? 1 : .35f;
    }

    @Override public int getLightColor(float partial) { return smoke ? super.getLightColor(partial) : 0xf000f0; }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    public record Factory(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y,
                                                  double z, double dx, double dy, double dz) {
            return new WitherParticle(level, x, y, z, dx, dy, dz, sprites, type == ModParticles.WITHER_SMOKE.get());
        }
    }
}
