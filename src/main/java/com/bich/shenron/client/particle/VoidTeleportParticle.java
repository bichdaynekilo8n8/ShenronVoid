package com.bich.shenron.client.particle;

import com.bich.shenron.particle.VoidTeleportOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Five independent violet VFX sprites, inspired by teleport swirls, rings and
 * afterimages. Never re-renders the GeckoLib boss, so it is shader-safe and
 * cannot change its animations, hitbox, visibility or teleport results.
 */
public final class VoidTeleportParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 4;
    private final int style;
    private final float radius;
    private final float bossHeight;

    private VoidTeleportParticle(ClientLevel level, double x, double y, double z,
                                 SpriteSet sprites, VoidTeleportOptions options) {
        super(level, x, y, z);
        this.style = Mth.clamp(options.style(), 0, LAST_SPRITE);
        this.radius = Mth.clamp(options.radius(), 0.55F, 3.0F);
        this.bossHeight = Mth.clamp(options.height(), 1.0F, 6.0F);
        this.lifetime = switch (this.style) {
            case VoidTeleportOptions.DEPARTURE -> 6;
            case VoidTeleportOptions.ARRIVAL_RING -> 8;
            case VoidTeleportOptions.AFTERIMAGE -> 7;
            case VoidTeleportOptions.RIBBON -> 7;
            default -> 6;
        };
        this.gravity = 0;
        this.friction = 1;
        this.hasPhysics = false;
        this.setSprite(sprites.get(this.style, LAST_SPRITE));
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (++this.age >= this.lifetime) {
            this.remove();
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float progress = Mth.clamp((this.age + partialTick) / (float) this.lifetime,
                0.0F, 1.0F);
        float fade = 1.0F - progress;
        Vec3 eye = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - eye.x());
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - eye.y());
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - eye.z());

        switch (this.style) {
            case VoidTeleportOptions.DEPARTURE -> {
                float swell = 1.3F * (1.0F - progress) + 0.10F;
                float glow = (float) Math.sin(Math.PI * Math.min(0.99F, progress));
                Quaternionf spin = new Quaternionf(camera.rotation())
                        .rotateZ(progress * 5.7F);
                billboard(buffer, spin, px, py + bossHeight * 0.51F, pz,
                        radius * swell, radius * swell, 0.80F * glow);
            }
            case VoidTeleportOptions.ARRIVAL_RING -> {
                float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
                float scale = radius * (0.35F + 1.75F * eased);
                horizontalRing(buffer, px, py + 0.10F, pz, scale, 0.78F * fade);
                verticalRing(buffer, px, py + bossHeight * 0.44F, pz,
                        scale * 0.67F, 0.29F * fade);
            }
            case VoidTeleportOptions.AFTERIMAGE -> {
                // A pale silhouette is a stable GeckoLib-compatible afterimage.
                float floatUp = progress * 0.22F;
                float width = Math.max(radius * 0.65F, bossHeight * 0.26F);
                billboard(buffer, camera.rotation(), px, py + bossHeight * 0.52F + floatUp,
                        pz, width, bossHeight * 0.53F,
                        0.42F * fade * fade);
            }
            case VoidTeleportOptions.RIBBON -> {
                // Two crossed, gently twisting silver wisps at the destination.
                float size = radius * (0.70F + 0.30F * progress);
                float angle = progress * 1.4F;
                verticalRing(buffer, px, py + bossHeight * 0.46F, pz,
                        size, 0.54F * fade, angle);
            }
            default -> {
                float pulse = (0.30F + 1.3F * progress) * radius;
                billboard(buffer, camera.rotation(), px, py + bossHeight * 0.51F,
                        pz, pulse, pulse, 0.76F * fade);
            }
        }
    }

    private void horizontalRing(VertexConsumer buffer, float x, float y, float z,
                                float radius, float alpha) {
        Vector3f a = new Vector3f(x - radius, y, z - radius);
        Vector3f b = new Vector3f(x - radius, y, z + radius);
        Vector3f c = new Vector3f(x + radius, y, z + radius);
        Vector3f d = new Vector3f(x + radius, y, z - radius);
        quad(buffer, a, b, c, d, alpha);
    }

    private void verticalRing(VertexConsumer buffer, float x, float y, float z,
                              float radius, float alpha) {
        verticalRing(buffer, x, y, z, radius, alpha, 0.0F);
    }

    private void verticalRing(VertexConsumer buffer, float x, float y, float z,
                              float radius, float alpha, float angle) {
        float co = Mth.cos(angle);
        float si = Mth.sin(angle);
        quad(buffer, rotateY(x, y, z, -radius, -radius, 0, co, si),
                rotateY(x, y, z, -radius, radius, 0, co, si),
                rotateY(x, y, z, radius, radius, 0, co, si),
                rotateY(x, y, z, radius, -radius, 0, co, si), alpha);
        quad(buffer, rotateY(x, y, z, 0, -radius, -radius, co, si),
                rotateY(x, y, z, 0, radius, -radius, co, si),
                rotateY(x, y, z, 0, radius, radius, co, si),
                rotateY(x, y, z, 0, -radius, radius, co, si), alpha * 0.74F);
    }

    private static Vector3f rotateY(float px, float py, float pz,
                                    float x, float y, float z, float co, float si) {
        return new Vector3f(px + x * co - z * si, py + y, pz + x * si + z * co);
    }

    private void billboard(VertexConsumer buffer, Quaternionf cameraRotation,
                           float x, float y, float z, float halfWidth,
                           float halfHeight, float alpha) {
        quad(buffer,
                transform(cameraRotation, x, y, z, -halfWidth, -halfHeight),
                transform(cameraRotation, x, y, z, -halfWidth, halfHeight),
                transform(cameraRotation, x, y, z, halfWidth, halfHeight),
                transform(cameraRotation, x, y, z, halfWidth, -halfHeight), alpha);
    }

    private static Vector3f transform(Quaternionf rotation, float x, float y, float z,
                                      float localX, float localY) {
        Vector3f point = new Vector3f(localX, localY, 0);
        rotation.transform(point);
        return point.add(x, y, z);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d, float opacity) {
        vertex(buffer, a, 0, 0, opacity);
        vertex(buffer, b, 0, 1, opacity);
        vertex(buffer, c, 1, 1, opacity);
        vertex(buffer, d, 1, 0, opacity);
        vertex(buffer, d, 1, 0, opacity);
        vertex(buffer, c, 1, 1, opacity);
        vertex(buffer, b, 0, 1, opacity);
        vertex(buffer, a, 0, 0, opacity);
    }

    private void vertex(VertexConsumer buffer, Vector3f p, float u, float v, float alpha) {
        buffer.addVertex(p.x(), p.y(), p.z())
                .setUv(Mth.lerp(u, this.getU0(), this.getU1()),
                        Mth.lerp(v, this.getV0(), this.getV1()))
                .setColor(0.67F, 0.38F, 1.0F, Mth.clamp(alpha, 0, 1))
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<VoidTeleportOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(VoidTeleportOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double sx, double sy, double sz) {
            return new VoidTeleportParticle(level, x, y, z, this.sprites, options);
        }
    }
}
