package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Gold-tinted fade particles for Abyss Strike. No entity or damage logic. */
public final class AbyssSilverAccentParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final Kind kind;
    private final float initialSize;

    private enum Kind { SPARK, MIST, SHARD }

    private AbyssSilverAccentParticle(ClientLevel level,double x,double y,double z,
                                      double vx,double vy,double vz,SpriteSet sprites,Kind kind) {
        super(level,x,y,z);
        this.sprites = sprites;
        this.kind = kind;
        this.xd = vx; this.yd = vy; this.zd = vz;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = kind == Kind.MIST ? .79F : kind == Kind.SHARD ? .74F : .88F;
        this.lifetime = 5 + this.random.nextInt(4);
        this.initialSize = (kind == Kind.MIST ? .16F : .08F)
                + this.random.nextFloat() * (kind == Kind.MIST ? .10F : .09F);
        this.quadSize = initialSize;
        // Shared only by ABYSS_STRIKE: warm gold sparks, shards and haze.
        this.rCol = kind == Kind.MIST ? .91F : 1.0F;
        this.gCol = kind == Kind.MIST ? .61F : .81F;
        this.bCol = kind == Kind.MIST ? .21F : .31F;
        this.alpha = kind == Kind.MIST ? .58F : 1.0F;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float t = Math.min(1.0F,(float)this.age / this.lifetime);
        this.alpha = (kind == Kind.MIST ? .58F : 1.0F) * (1.0F-t)*(1.0F-t);
        if (kind == Kind.MIST) this.quadSize = initialSize * (1.0F + .3F*t);
        this.setSpriteFromAge(sprites);
    }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    private static abstract class BaseFactory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final Kind kind;
        protected BaseFactory(SpriteSet sprites, Kind kind) {
            this.sprites = sprites;
            this.kind = kind;
        }
        @Override
        public Particle createParticle(SimpleParticleType type,ClientLevel level,
                                       double x,double y,double z,
                                       double vx,double vy,double vz) {
            return new AbyssSilverAccentParticle(level,x,y,z,vx,vy,vz,sprites,kind);
        }
    }

    public static final class SparkFactory extends BaseFactory {
        public SparkFactory(SpriteSet sprites) { super(sprites,Kind.SPARK); }
    }
    public static final class MistFactory extends BaseFactory {
        public MistFactory(SpriteSet sprites) { super(sprites,Kind.MIST); }
    }
    public static final class ShardFactory extends BaseFactory {
        public ShardFactory(SpriteSet sprites) { super(sprites,Kind.SHARD); }
    }
}
