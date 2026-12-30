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

/**
 * Three independently textured pieces of a golden crescent: a hard blade,
 * a soft outer halo and an X-shaped, tapered speed wake. No client-side damage.
 * The 3D mesh is built perpendicular to the travel axis, not camera-facing.
 */
public final class AbyssSlashParticle extends TextureSheetParticle {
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
        var rotation = new Quaternionf().rotationY((float) Math.toRadians(yaw))
                .rotateX((float) Math.toRadians(pitch)).rotateZ((float) Math.toRadians(roll));
        quadSize = visualScale * (layer == 1 ? 1.385F : 1.30F);
        renderRotatedQuad(buffer, camera, rotation, partialTick);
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
