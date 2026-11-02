package com.bich.shenron.client.particle;

import com.bich.shenron.particle.BlackHoleOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * BLACK_HOLE: an original, shader-independent singularity inspired by
 * dimensional-rift and vortex effects. All meshes are drawn by ONE particle,
 * so a 140-tick skill needs no per-tick particle packets or entity models.
 *
 * The visuals never affect collision, suction, damage, or boss AI.
 */
public final class ShenronBlackHoleParticle extends TextureSheetParticle {
    private static final float TWO_PI = (float) (Math.PI * 2.0D);
    private static final int LAST_SPRITE = 4;
    private final SpriteSet sprites;
    private final int stage;
    private final float seed;

    private ShenronBlackHoleParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, BlackHoleOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.stage = options.stage() == BlackHoleOptions.DETONATION
                ? BlackHoleOptions.DETONATION : BlackHoleOptions.ACTIVE;
        this.seed = random.nextFloat() * TWO_PI;
        this.lifetime = this.stage == BlackHoleOptions.ACTIVE ? 140 : 17;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, LAST_SPRITE));
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) remove();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = age + partialTick;
        float progress = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (progress >= 1.0F) return;

        Vec3 cam = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTick, xo, x) - cam.x);
        float cy = (float) (Mth.lerp(partialTick, yo, y) - cam.y);
        float cz = (float) (Mth.lerp(partialTick, zo, z) - cam.z);

        // Camera-aligned axes for the spherical event-horizon illusion.
        Vec3 forward = new Vec3(-cx, -cy, -cz);
        if (forward.lengthSqr() < 0.001D) forward = new Vec3(0.0D, 0.0D, 1.0D);
        forward = forward.normalize();
        Vec3 right = new Vec3(forward.z, 0.0D, -forward.x);
        if (right.lengthSqr() < 0.001D) right = new Vec3(1.0D, 0.0D, 0.0D);
        right = right.normalize();
        Vec3 up = forward.cross(right).normalize();

        if (stage == BlackHoleOptions.ACTIVE) {
            singularity(buffer, cx, cy, cz, right, up, time);
        } else {
            detonation(buffer, cx, cy, cz, right, up, time, progress);
        }
    }

    private void singularity(VertexConsumer buffer, float cx, float cy, float cz,
                             Vec3 right, Vec3 up, float time) {
        float opening = Mth.clamp(time / 12.0F, 0.0F, 1.0F);
        opening = 1.0F - (1.0F - opening) * (1.0F - opening);
        float collapse = Mth.clamp((time - 128.0F) / 12.0F, 0.0F, 1.0F);
        float scale = opening * (1.0F - 0.46F * collapse);
        float glow = 0.74F + 0.26F * Mth.sin(time * 0.14F);
        float spin = seed + time * (0.060F + 0.025F * collapse);

        // Dim halo first, then an almost black centre; sprite has a soft edge.
        setSprite(sprites.get(2, LAST_SPRITE));
        billboard(buffer, cx, cy, cz, 2.25F * scale, right, up,
                0.15F, 0.035F, 0.29F, opening * (0.24F + glow * 0.13F));
        setSprite(sprites.get(0, LAST_SPRITE));
        billboard(buffer, cx, cy, cz, 1.22F * scale, right, up,
                0.012F, 0.006F, 0.025F, opening * 0.99F);

        // A pair of moving lens rings gives apparent bending without a screen shader.
        setSprite(sprites.get(1, LAST_SPRITE));
        billboard(buffer, cx, cy, cz, (1.50F + 0.08F * Mth.sin(time * 0.16F)) * scale,
                right, up, 0.48F, 0.15F, 0.85F, opening * 0.72F);
        billboard(buffer, cx, cy, cz, 1.86F * scale, right, up,
                0.11F, 0.44F, 0.72F, opening * 0.29F);

        // Three counter-rotating, tilted accretion rings, limited to the 4-block
        // visual radius around the centre (the actual pull uses an 8x8x8 AABB).
        ring(buffer, cx, cy, cz, 2.00F * scale, 0.11F * scale,
                0.24F, spin, 0.0F, 0.60F, 0.23F, 0.87F, opening * 0.73F);
        ring(buffer, cx, cy, cz, 2.54F * scale, 0.09F * scale,
                -0.63F, -spin * 0.78F, 0.44F, 0.22F, 0.58F, 0.94F, opening * 0.51F);
        ring(buffer, cx, cy, cz, 3.06F * scale, 0.055F * scale,
                0.92F, spin * 0.47F, -0.31F, 0.16F, 0.28F, 0.62F, opening * 0.34F);

        // Eight slowly precessing streamers spiral into the event horizon.
        setSprite(sprites.get(3, LAST_SPRITE));
        for (int stream = 0; stream < 8; stream++) {
            float phase = seed + TWO_PI * stream / 8.0F + time * 0.040F;
            Vec3 last = null;
            for (int i = 0; i <= 12; i++) {
                float u = i / 12.0F;
                float radius = (3.78F - 3.12F * u) * scale;
                float theta = phase + u * (4.0F + 1.4F * collapse);
                Vec3 point = new Vec3(cx + Mth.cos(theta) * radius,
                        cy + Mth.sin(theta * 1.65F + stream) * 0.35F * scale,
                        cz + Mth.sin(theta) * radius);
                if (last != null) {
                    ribbon(buffer, last, point, (0.028F + 0.040F * (1.0F - u)) * scale,
                            0.16F, 0.34F + stream * 0.016F, 0.69F,
                            opening * (0.12F + 0.24F * u));
                }
                last = point;
            }
        }

        // Deterministic flickering arcs: purple outer edge + dark lightning core.
        setSprite(sprites.get(4, LAST_SPRITE));
        for (int arc = 0; arc < 4; arc++) {
            float flicker = Mth.sin(time * (0.41F + arc * 0.11F) + arc * 2.6F);
            if (flicker < -0.25F) continue;
            float a0 = seed + arc * 1.71F + Mth.floor(time / 4.0F) * 0.39F;
            Vec3 last = null;
            for (int i = 0; i <= 6; i++) {
                float u = i / 6.0F;
                float theta = a0 + u * 0.82F;
                float jag = 0.16F * Mth.sin(i * 8.3F + arc * 13.7F + Mth.floor(time / 3.0F));
                float radius = (1.43F + jag + 0.20F * Mth.sin(u * TWO_PI)) * scale;
                Vec3 point = new Vec3(cx + Mth.cos(theta) * radius,
                        cy + (0.36F * Mth.sin(theta * 2.1F) + jag) * scale,
                        cz + Mth.sin(theta) * radius);
                if (last != null) {
                    ribbon(buffer, last, point, 0.095F * scale,
                            0.43F, 0.15F, 0.66F, opening * 0.64F);
                    ribbon(buffer, last, point, 0.040F * scale,
                            0.025F, 0.006F, 0.052F, opening * 0.97F);
                }
                last = point;
            }
        }
    }

    private void detonation(VertexConsumer buffer, float cx, float cy, float cz,
                            Vec3 right, Vec3 up, float time, float t) {
        float wave = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        float radius = 0.24F + 7.76F * wave;
        float fade = (1.0F - t) * (1.0F - 0.18F * t);
        float flash = Mth.clamp(1.0F - time / 5.0F, 0.0F, 1.0F);

        setSprite(sprites.get(2, LAST_SPRITE));
        billboard(buffer, cx, cy, cz, 1.15F + 2.2F * wave, right, up,
                0.72F, 0.44F, 1.0F, flash * 0.67F);

        // Three orthogonal waves reveal the real spherical eight-block damage area.
        ring(buffer, cx, cy, cz, radius, 0.19F + 0.11F * fade,
                0.0F, time * 0.08F, 0.0F, 0.60F, 0.27F, 0.91F, fade * 0.83F);
        ring(buffer, cx, cy, cz, radius, 0.14F + 0.09F * fade,
                (float) Math.PI * 0.5F, -time * 0.09F, 0.0F,
                0.38F, 0.19F, 0.78F, fade * 0.69F);
        ring(buffer, cx, cy, cz, radius * 0.96F, 0.11F + 0.07F * fade,
                (float) Math.PI * 0.5F, time * 0.12F, (float) Math.PI * 0.5F,
                0.15F, 0.59F, 0.82F, fade * 0.47F);

        setSprite(sprites.get(4, LAST_SPRITE));
        for (int i = 0; i < 12; i++) {
            float theta = seed + TWO_PI * i / 12.0F + wave * 0.25F;
            float dist = radius * (0.72F + (i % 3) * 0.08F);
            Vec3 a = new Vec3(cx + Mth.cos(theta) * dist,
                    cy + Mth.sin(theta * 2.0F) * dist * 0.25F,
                    cz + Mth.sin(theta) * dist);
            Vec3 b = a.add(Mth.cos(theta) * 0.62F * fade,
                    Mth.sin(theta * 1.7F) * 0.38F * fade,
                    Mth.sin(theta) * 0.62F * fade);
            ribbon(buffer, a, b, 0.045F + 0.065F * fade,
                    0.49F, 0.24F, 0.82F, fade * 0.73F);
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float radius, float thickness, float tilt,
                      float angle, float yaw, float r, float g, float b, float alpha) {
        setSprite(sprites.get(1, LAST_SPRITE));
        int segments = 48;
        for (int i = 0; i < segments; i++) {
            float a = angle + TWO_PI * i / segments;
            float next = angle + TWO_PI * (i + 1) / segments;
            Vec3 aOuter = ringPoint(x, y, z, radius + thickness, a, tilt, yaw);
            Vec3 aInner = ringPoint(x, y, z, radius - thickness, a, tilt, yaw);
            Vec3 bInner = ringPoint(x, y, z, radius - thickness, next, tilt, yaw);
            Vec3 bOuter = ringPoint(x, y, z, radius + thickness, next, tilt, yaw);
            quad(buffer, aOuter, aInner, bInner, bOuter, r, g, b, alpha);
        }
    }

    private Vec3 ringPoint(float x, float y, float z, float radius,
                           float theta, float tilt, float yaw) {
        float px = Mth.cos(theta) * radius;
        float py = Mth.sin(theta) * Mth.sin(tilt) * radius;
        float pz = Mth.sin(theta) * Mth.cos(tilt) * radius;
        return new Vec3(x + px * Mth.cos(yaw) - pz * Mth.sin(yaw),
                y + py, z + px * Mth.sin(yaw) + pz * Mth.cos(yaw));
    }

    private void billboard(VertexConsumer buffer, float x, float y, float z,
                           float size, Vec3 right, Vec3 up,
                           float r, float g, float b, float alpha) {
        Vec3 centre = new Vec3(x, y, z);
        Vec3 u = right.scale(size), v = up.scale(size);
        quad(buffer, centre.subtract(u).subtract(v), centre.subtract(u).add(v),
                centre.add(u).add(v), centre.add(u).subtract(v), r, g, b, alpha);
    }

    private void ribbon(VertexConsumer buffer, Vec3 a, Vec3 b, float width,
                        float r, float g, float blue, float alpha) {
        Vec3 tangent = b.subtract(a);
        if (tangent.lengthSqr() < 0.00001D) return;
        Vec3 side = new Vec3(-tangent.z, 0.0D, tangent.x);
        if (side.lengthSqr() < 0.00001D) side = new Vec3(1.0D, 0.0D, 0.0D);
        side = side.normalize().scale(width);
        quad(buffer, a.subtract(side), a.add(side),
                b.add(side), b.subtract(side), r, g, blue, alpha);
    }

    private void quad(VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                      float r, float g, float blue, float alpha) {
        vertex(buffer, a, 0.0F, 0.0F, r, g, blue, alpha);
        vertex(buffer, b, 0.0F, 1.0F, r, g, blue, alpha);
        vertex(buffer, c, 1.0F, 1.0F, r, g, blue, alpha);
        vertex(buffer, d, 1.0F, 0.0F, r, g, blue, alpha);
        vertex(buffer, d, 1.0F, 0.0F, r, g, blue, alpha * 0.80F);
        vertex(buffer, c, 1.0F, 1.0F, r, g, blue, alpha * 0.80F);
        vertex(buffer, b, 0.0F, 1.0F, r, g, blue, alpha * 0.80F);
        vertex(buffer, a, 0.0F, 0.0F, r, g, blue, alpha * 0.80F);
    }

    private void vertex(VertexConsumer buffer, Vec3 pos, float u, float v,
                        float r, float g, float b, float alpha) {
        buffer.addVertex((float) pos.x, (float) pos.y, (float) pos.z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(r, g, b, Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double spread = stage == BlackHoleOptions.DETONATION ? 8.5D : 4.5D;
        return new AABB(x - spread, y - spread, z - spread,
                x + spread, y + spread, z + spread);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<BlackHoleOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(BlackHoleOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronBlackHoleParticle(level, x, y, z, sprites, options);
        }
    }
}
