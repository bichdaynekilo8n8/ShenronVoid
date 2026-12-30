package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Original phase-2 summoning graphics: a rotating floor rune, crossed spectral
 * silhouette planes and floating shards. Only graphics are simulated here.
 * The real ShenronBossEntity clone, its AI, health and hitbox remain server owned.
 */
public final class ShenronShadowCloneParticle extends TextureSheetParticle {
    private enum Kind { RING, VEIL, SHARD }
    private final Kind kind;
    private final float baseSize;

    private ShenronShadowCloneParticle(ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz,
                                       SpriteSet sprites, Kind kind) {
        super(level, x, y, z);
        this.kind = kind;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.friction = 0.89F;
        this.lifetime = kind == Kind.RING ? 21 : kind == Kind.VEIL ? 18 : 16 + random.nextInt(8);
        this.baseSize = kind == Kind.RING ? 1.12F : kind == Kind.VEIL ? 1.20F
                : 0.14F + random.nextFloat() * 0.13F;
        this.quadSize = baseSize;
        this.xd = kind == Kind.SHARD ? vx : 0;
        this.yd = kind == Kind.SHARD ? vy + 0.018D : 0;
        this.zd = kind == Kind.SHARD ? vz : 0;
        this.rCol = kind == Kind.SHARD ? 0.74F : 0.78F;
        this.gCol = kind == Kind.SHARD ? 0.91F : 0.88F;
        this.bCol = 1.0F;
        this.alpha = kind == Kind.RING ? 0.78F : 0.7F;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float progress = Mth.clamp((float) this.age / this.lifetime, 0.0F, 1.0F);
        float envelope = Mth.sin(progress * (float) Math.PI);
        this.alpha = (kind == Kind.SHARD ? 0.9F : 0.78F) * envelope;
        this.quadSize = this.baseSize * (kind == Kind.RING
                ? 0.62F + progress * 0.92F
                : kind == Kind.VEIL ? 0.74F + progress * 0.28F
                : 1.0F - 0.6F * progress);
        if (kind == Kind.SHARD) {
            this.yd += 0.0016D;
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        if (kind == Kind.SHARD) {
            super.render(buffer, camera, partialTick);
            return;
        }
        float time = this.age + partialTick;
        float t = Mth.clamp(time / this.lifetime, 0.0F, 1.0F);
        float a = (kind == Kind.RING ? 0.86F : 0.70F) * Mth.sin(t * (float) Math.PI);
        if (a <= 0.001F) return;
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        if (kind == Kind.RING)
            SkillMeshes.ground(Asset.SHADOW_GATE, this, point, baseSize, baseSize, a, time, Priority.BODY);
        else SkillMeshes.model(Asset.CLONE_FOG, this, point, SkillMeshes.FORWARD,
                baseSize, 2 * baseSize, baseSize, a, time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    private abstract static class BaseFactory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final Kind kind;
        protected BaseFactory(SpriteSet sprites, Kind kind) {
            this.sprites = sprites;
            this.kind = kind;
        }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new ShenronShadowCloneParticle(level, x, y, z, vx, vy, vz, sprites, kind);
        }
    }
    public static final class RingFactory extends BaseFactory {
        public RingFactory(SpriteSet sprites) { super(sprites, Kind.RING); }
    }
    public static final class VeilFactory extends BaseFactory {
        public VeilFactory(SpriteSet sprites) { super(sprites, Kind.VEIL); }
    }
    public static final class ShardFactory extends BaseFactory {
        public ShardFactory(SpriteSet sprites) { super(sprites, Kind.SHARD); }
    }
}
