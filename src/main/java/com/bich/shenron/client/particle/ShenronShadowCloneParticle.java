package com.bich.shenron.client.particle;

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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Original phase-2 summoning graphics: a rotating floor rune, crossed spectral
 * silhouette planes and floating shards. Only graphics are simulated here.
 * The real ShenronBossEntity clone, its AI, health and hitbox remain server owned.
 */
public final class ShenronShadowCloneParticle extends TextureSheetParticle {
    private enum Kind { RING, VEIL, SHARD }
    private final Kind kind;
    private final float seed;
    private final float baseSize;

    private ShenronShadowCloneParticle(ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz,
                                       SpriteSet sprites, Kind kind) {
        super(level, x, y, z);
        this.kind = kind;
        this.seed = random.nextFloat() * 6.28318F;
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
        Vec3 pos = camera.getPosition();
        float x = (float) (Mth.lerp(partialTick, xo, this.x) - pos.x());
        float y = (float) (Mth.lerp(partialTick, yo, this.y) - pos.y());
        float z = (float) (Mth.lerp(partialTick, zo, this.z) - pos.z());
        if (kind == Kind.RING) {
            // A flat rotating magic circle inspired by Mowzie's rings. Draw
            // both sides so it remains visible from beneath a flying clone.
            float size = this.baseSize * (0.65F + 0.7F * t);
            float rotation = seed + time * 0.067F;
            float cos = Mth.cos(rotation), sin = Mth.sin(rotation);
            Vector3f p0 = spin(x, y, z, -size, -size, cos, sin);
            Vector3f p1 = spin(x, y, z, -size,  size, cos, sin);
            Vector3f p2 = spin(x, y, z,  size,  size, cos, sin);
            Vector3f p3 = spin(x, y, z,  size, -size, cos, sin);
            quad(buffer, p0, p1, p2, p3, a);
            quad(buffer, p3, p2, p1, p0, a * 0.66F);
        } else {
            // A lightweight crossed-plane shell visually resolves into the
            // actual GeckoLib Shenron model, not a second rendered entity.
            float w = this.baseSize * (0.58F + 0.22F * t);
            float h = 1.48F * (0.70F + 0.35F * t);
            float rotation = seed + t * 0.9F;
            for (int k = 0; k < 2; k++) {
                float angle = rotation + k * ((float) Math.PI * 0.5F);
                float co = Mth.cos(angle), si = Mth.sin(angle);
                Vector3f p0 = new Vector3f(x - co*w, y - h, z - si*w);
                Vector3f p1 = new Vector3f(x - co*w, y + h, z - si*w);
                Vector3f p2 = new Vector3f(x + co*w, y + h, z + si*w);
                Vector3f p3 = new Vector3f(x + co*w, y - h, z + si*w);
                quad(buffer, p0, p1, p2, p3, a * (k == 0 ? 0.63F : 0.48F));
                quad(buffer, p3, p2, p1, p0, a * 0.35F);
            }
        }
    }

    private static Vector3f spin(float x, float y, float z,
                                 float px, float pz, float c, float s) {
        return new Vector3f(x + px*c - pz*s, y, z + px*s + pz*c);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d, float alpha) {
        vertex(buffer, a, 0, 0, alpha);
        vertex(buffer, b, 0, 1, alpha);
        vertex(buffer, c, 1, 1, alpha);
        vertex(buffer, d, 1, 0, alpha);
    }

    private void vertex(VertexConsumer buffer, Vector3f p, float u, float v, float a) {
        buffer.addVertex(p.x(), p.y(), p.z())
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(0.69F, 0.86F, 1.0F, Mth.clamp(a, 0F, 1F))
                .setLight(0xF000F0);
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
