package com.bich.shenron.client.particle;

import com.bich.shenron.particle.VoidSlashSwingOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** Scylla-style seven-frame slash using Shenron's silver-white textures. */
public final class VoidSlashSwingParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float yaw;
    private final float pitch;

    private VoidSlashSwingParticle(ClientLevel level, double x, double y, double z,
                                   SpriteSet sprites, VoidSlashSwingOptions options) {
        super(level, x, y, z, 0.0D, 0.0D, 0.0D);
        this.sprites = sprites;
        this.yaw = options.yaw();
        this.pitch = options.pitch();
        this.quadSize = Mth.clamp(options.scale(), 0.1F, 2.0F) * 3.25F;
        this.lifetime = 7;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        // VOID_SLASH: deep crimson, preserving the seven-frame alpha masks.
        this.setColor(0.96F, 0.16F, 0.25F);
        this.setAlpha(1.0F);
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        // Match the Cataclysm frame schedule: include the seventh sprite.
        if (this.age++ >= this.lifetime) {
            this.remove();
        } else {
            this.setSpriteFromAge(this.sprites);
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        var rotation = new Quaternionf().rotationY((float) Math.toRadians(yaw))
                .rotateX((float) Math.toRadians(pitch));
        renderRotatedQuad(buffer, camera, rotation, partialTick);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    public static final class Factory implements ParticleProvider<VoidSlashSwingOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(VoidSlashSwingOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new VoidSlashSwingParticle(level, x, y, z, this.sprites, options);
        }
    }
}
