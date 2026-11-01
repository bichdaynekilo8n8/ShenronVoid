package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Original monochrome sprites for the summoned sword, not an extra hit event. */
public final class ShenronGiantSwordParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final boolean impact;
    private final float baseSize;

    private ShenronGiantSwordParticle(ClientLevel level, double x, double y, double z,
                                     double vx, double vy, double vz,
                                     SpriteSet sprites, boolean impact) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.impact = impact;
        this.hasPhysics = false;
        this.gravity = 0;
        this.friction = 0.86F;
        this.lifetime = impact ? 12 : 13;
        this.xd = impact ? 0 : vx;
        this.yd = impact ? 0 : vy;
        this.zd = impact ? 0 : vz;
        this.baseSize = impact ? 2.0F : 0.15F + random.nextFloat() * 0.12F;
        this.quadSize = baseSize;
        this.rCol = impact ? 0.96F : 1.0F;
        this.gCol = impact ? 0.96F : 1.0F;
        this.bCol = impact ? 0.96F : 1.0F;
        this.alpha = 0.95F;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float t = Math.min(1.0F, (float) age / Math.max(1, lifetime));
        this.quadSize = baseSize * (impact ? 0.65F + 0.8F * t : 1.0F - 0.6F * t);
        this.alpha = (1.0F - t) * (1.0F - t) * 0.95F;
        setSpriteFromAge(sprites);
    }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    private abstract static class Factory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final boolean impact;

        protected Factory(SpriteSet sprites, boolean impact) {
            this.sprites = sprites;
            this.impact = impact;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronGiantSwordParticle(level, x, y, z, vx, vy, vz,
                    sprites, impact);
        }
    }

    public static final class SparkFactory extends Factory {
        public SparkFactory(SpriteSet sprites) { super(sprites, false); }
    }

    public static final class ImpactFactory extends Factory {
        public ImpactFactory(SpriteSet sprites) { super(sprites, true); }
    }
}
