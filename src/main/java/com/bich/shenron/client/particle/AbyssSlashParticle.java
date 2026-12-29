package com.bich.shenron.client.particle;

import com.bich.shenron.particle.AbyssSlashOptions;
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
 * Three independently textured pieces of a golden crescent: a hard blade,
 * a soft outer halo and an X-shaped, tapered speed wake. No client-side damage.
 * The 3D mesh is built perpendicular to the travel axis, not camera-facing.
 */
public final class AbyssSlashParticle extends TextureSheetParticle {
    private static final int BLADE_SEGMENTS = 24;
    private static final int WAKE_SEGMENTS = 6;
    private static final double FLIGHT_SPEED = 3.0D;

    private final float yaw;
    private final float pitch;
    private final float roll;
    private final float visualScale;
    private final int layer;

    private AbyssSlashParticle(ClientLevel level, double x, double y, double z,
                               SpriteSet sprites, AbyssSlashOptions options) {
        super(level, x, y, z);
        this.yaw = options.yaw();
        this.pitch = options.pitch();
        this.roll = options.roll();
        this.visualScale = Mth.clamp(options.scale(), 0.45F, 1.10F);
        this.layer = Mth.clamp(options.layer(), 0, 2);
        this.lifetime = 1;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        // ABYSS_STRIKE: antique gold blade with an amber outer halo.
        this.rCol = this.layer == 1 ? 0.94F : 1.0F;
        this.gCol = this.layer == 1 ? 0.53F : 0.75F;
        this.bCol = this.layer == 1 ? 0.14F : 0.29F;
        this.alpha = baseAlpha();
        this.setSprite(sprites.get(this.layer, 2));

        // Match the real 3-block-per-tick ray instead of lagging behind it.
        float yawRadians = (float) Math.toRadians(this.yaw);
        float pitchRadians = (float) Math.toRadians(this.pitch);
        this.xd = Mth.sin(yawRadians) * Mth.cos(pitchRadians) * FLIGHT_SPEED;
        this.yd = -Mth.sin(pitchRadians) * FLIGHT_SPEED;
        this.zd = Mth.cos(yawRadians) * Mth.cos(pitchRadians) * FLIGHT_SPEED;
    }

    private float baseAlpha() {
        return this.layer == 0 ? 0.98F : this.layer == 1 ? 0.43F : 0.68F;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        this.x += this.xd;
        this.y += this.yd;
        this.z += this.zd;
        this.alpha = baseAlpha() * 0.38F;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 cameraPosition = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - cameraPosition.x());
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - cameraPosition.y());
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - cameraPosition.z());
        Quaternionf rotation = new Quaternionf()
                .rotationY((float) Math.toRadians(this.yaw))
                .rotateX((float) Math.toRadians(this.pitch))
                .rotateZ((float) Math.toRadians(this.roll));

        if (this.layer == 2) {
            renderWake(buffer, rotation, px, py, pz);
        } else {
            renderCrescent(buffer, rotation, px, py, pz, this.layer == 1);
        }
    }

    private void renderCrescent(VertexConsumer buffer, Quaternionf rotation,
                                float px, float py, float pz, boolean halo) {
        // At scale .86 the endpoints are about 2.24 blocks apart, close to
        // the unchanged 1.10-block collision radius.
        float radius = 1.30F;
        float thickness = halo ? 0.29F : 0.17F;
        float offsetZ = halo ? -0.045F : 0.025F;
        float size = this.visualScale * (halo ? 1.065F : 1.0F);
        for (int i = 0; i < BLADE_SEGMENTS; i++) {
            float t0 = -1.0F + 2.0F * i / BLADE_SEGMENTS;
            float t1 = -1.0F + 2.0F * (i + 1) / BLADE_SEGMENTS;
            float w0 = ribbonWidth(t0, thickness);
            float w1 = ribbonWidth(t1, thickness);
            float x0 = radius * t0;
            float x1 = radius * t1;
            float y0 = crescentHeight(t0);
            float y1 = crescentHeight(t1);
            float z0 = offsetZ + 0.12F * (1.0F - t0 * t0);
            float z1 = offsetZ + 0.12F * (1.0F - t1 * t1);

            Vector3f a = point(rotation, px, py, pz, x0, y0 + w0, z0, size);
            Vector3f b = point(rotation, px, py, pz, x0, y0 - w0, z0, size);
            Vector3f c = point(rotation, px, py, pz, x1, y1 - w1, z1, size);
            Vector3f d = point(rotation, px, py, pz, x1, y1 + w1, z1, size);
            float u0 = (float) i / BLADE_SEGMENTS;
            float u1 = (float) (i + 1) / BLADE_SEGMENTS;
            quad(buffer, a, b, c, d, u0, 0.0F, u1, 1.0F);
        }
    }

    private static float crescentHeight(float t) {
        return -0.13F + 0.48F * t * t;
    }

    private static float ribbonWidth(float t, float thickness) {
        return 0.003F + thickness * (float) Math.pow(
                Math.max(0.0F, 1.0F - t * t), 0.72D);
    }

    private void renderWake(VertexConsumer buffer, Quaternionf rotation,
                            float px, float py, float pz) {
        // UV U runs along travel distance; the faint tail tapers to a sharp head.
        float size = this.visualScale;
        for (int i = 0; i < WAKE_SEGMENTS; i++) {
            float t0 = (float) i / WAKE_SEGMENTS;
            float t1 = (float) (i + 1) / WAKE_SEGMENTS;
            float z0 = -3.42F + 3.25F * t0;
            float z1 = -3.42F + 3.25F * t1;
            float w0 = 0.013F + 0.225F * t0 * t0;
            float w1 = 0.013F + 0.225F * t1 * t1;
            float swing0 = 0.06F * Mth.sin(t0 * (float) Math.PI);
            float swing1 = 0.06F * Mth.sin(t1 * (float) Math.PI);

            // Crossed planes retain volume when viewed from the side.
            quad(buffer,
                    point(rotation, px, py, pz, swing0 - w0, 0.0F, z0, size),
                    point(rotation, px, py, pz, swing0 + w0, 0.0F, z0, size),
                    point(rotation, px, py, pz, swing1 + w1, 0.0F, z1, size),
                    point(rotation, px, py, pz, swing1 - w1, 0.0F, z1, size),
                    t0, 0.0F, t1, 1.0F);
            quad(buffer,
                    point(rotation, px, py, pz, 0.0F, swing0 - w0 * 0.75F, z0, size),
                    point(rotation, px, py, pz, 0.0F, swing0 + w0 * 0.75F, z0, size),
                    point(rotation, px, py, pz, 0.0F, swing1 + w1 * 0.75F, z1, size),
                    point(rotation, px, py, pz, 0.0F, swing1 - w1 * 0.75F, z1, size),
                    t0, 0.0F, t1, 1.0F);
        }
    }

    private static Vector3f point(Quaternionf rotation,
                                   float px, float py, float pz,
                                   float x, float y, float z, float size) {
        Vector3f point = new Vector3f(x * size, y * size, z * size);
        rotation.transform(point);
        return point.add(px, py, pz);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d,
                      float u0, float v0, float u1, float v1) {
        add(buffer, a, u0, v0);
        add(buffer, b, u0, v1);
        add(buffer, c, u1, v1);
        add(buffer, d, u1, v0);
        // Keep both winding orders for homing turns and players behind a slash.
        add(buffer, d, u1, v0);
        add(buffer, c, u1, v1);
        add(buffer, b, u0, v1);
        add(buffer, a, u0, v0);
    }

    private void add(VertexConsumer buffer, Vector3f point, float u, float v) {
        buffer.addVertex(point.x(), point.y(), point.z())
                .setUv(Mth.lerp(u, this.getU0(), this.getU1()),
                        Mth.lerp(v, this.getV0(), this.getV1()))
                .setColor(this.rCol, this.gCol, this.bCol, this.alpha)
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

    /** Replays the source's three slash layers at an authoritative projectile sample. */
    public static void emitSnapshot(ClientLevel level, Vec3 at, Vec3 direction, float scale, float roll) {
        if (direction.lengthSqr() < 1e-8 || !Double.isFinite(direction.lengthSqr())) return;
        float yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
        for (int layer = 0; layer < 3; layer++) {
            level.addParticle(new AbyssSlashOptions(scale, yaw, pitch, roll, layer),
                    at.x, at.y, at.z, 0, 0, 0);
        }
    }

    public static final class Factory implements ParticleProvider<AbyssSlashOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(AbyssSlashOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double sx, double sy, double sz) {
            return new AbyssSlashParticle(level, x, y, z, sprites, options);
        }
    }
}
