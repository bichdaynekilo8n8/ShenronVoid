package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Cool blue-gray mist with a lightweight, fading billboard. */
public final class SandStormParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    private SandStormParticle(ClientLevel level, double x, double y, double z,
                              SpriteSet sprites, double dx, double dy, double dz) {
        super(level, x, y, z, dx, dy, dz);
        this.sprites = sprites;
        this.xd = dx;
        this.yd = dy;
        this.zd = dz;
        this.gravity = 0.0F;
        this.friction = 0.96F;
        this.quadSize *= 1.85F;
        this.lifetime = 34 + random.nextInt(17);
        this.setColor(0.26F, 0.56F, 0.67F);
        this.setAlpha(0.35F);
        this.setSpriteFromAge(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public float getQuadSize(float partialTick) {
        float fraction = ((float) age + partialTick) / (float) lifetime;
        return quadSize * Math.max(0.0F, 1.0F - fraction / 1.5F);
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        setAlpha(0.35F * Math.max(0.0F, 1.0F - age / (float) lifetime));
        setSpriteFromAge(sprites);
    }

    public static final class Factory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Factory(SpriteSet sprites) { this.sprites = sprites; }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new SandStormParticle(level, x, y, z, sprites, dx, dy, dz);
        }
    }
}
