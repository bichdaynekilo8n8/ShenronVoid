package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Purely client-side sapphire laser visuals; hit detection stays server authoritative. */
public final class SkyLaserParticle extends TextureSheetParticle {
    private enum Kind { BEAM, SPARK, IMPACT }
    private final SpriteSet sprites;
    private final Kind kind;
    private final float baseSize;

    private SkyLaserParticle(ClientLevel level, double x, double y, double z,
                             double vx, double vy, double vz, SpriteSet sprites, Kind kind) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.kind = kind;
        this.hasPhysics = false;
        this.gravity = 0;
        this.friction = 0.84F;
        this.lifetime = kind == Kind.BEAM ? 9 : kind == Kind.IMPACT ? 12 : 10;
        this.xd = kind == Kind.BEAM ? 0 : vx;
        this.yd = kind == Kind.BEAM ? 0 : vy;
        this.zd = kind == Kind.BEAM ? 0 : vz;
        // Minecraft quads extend +/-quadSize: 0.9 matches the server's
        // 1.8-block laser hitbox instead of drawing a 2.8-block-wide beam.
        this.baseSize = kind == Kind.BEAM ? 0.90F : kind == Kind.IMPACT ? 0.90F : 0.11F + random.nextFloat() * 0.13F;
        this.quadSize = baseSize;
        this.rCol = kind == Kind.SPARK ? 0.79F : 0.90F;
        this.gCol = kind == Kind.SPARK ? 0.75F : 0.90F;
        this.bCol = 1.0F;
        this.alpha = kind == Kind.BEAM ? 0.85F : 0.95F;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float t = Math.min(1F, (float) age / lifetime);
        this.quadSize = baseSize * (kind == Kind.IMPACT ? 0.55F + 1.05F * t : kind == Kind.BEAM ? 1F - 0.15F * t : 1F - 0.35F * t);
        this.alpha = (kind == Kind.BEAM ? 0.85F : 0.95F) * (1F - t) * (1F - t * 0.35F);
        this.setSpriteFromAge(sprites);
    }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    private abstract static class BaseFactory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final Kind kind;
        protected BaseFactory(SpriteSet sprites, Kind kind) { this.sprites = sprites; this.kind = kind; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new SkyLaserParticle(level, x, y, z, vx, vy, vz, sprites, kind);
        }
    }
    public static final class BeamFactory extends BaseFactory {
        public BeamFactory(SpriteSet sprites) { super(sprites, Kind.BEAM); }
    }
    public static final class SparkFactory extends BaseFactory {
        public SparkFactory(SpriteSet sprites) { super(sprites, Kind.SPARK); }
    }
    public static final class ImpactFactory extends BaseFactory {
        public ImpactFactory(SpriteSet sprites) { super(sprites, Kind.IMPACT); }
    }
}
