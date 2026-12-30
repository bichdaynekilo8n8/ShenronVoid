package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.particle.VoidPulseOptions;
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

/**
 * Electric-cyan 3D missile and crossed luminous wake for Shenron's VOID_PULSE.
 * The authoritative projectile stays in ShenronPhase1ProjectileSystem: this is visual only.
 */
public final class VoidPulseParticle extends TextureSheetParticle {
    private final float yaw;
    private final float pitch;

    private VoidPulseParticle(ClientLevel level, double x, double y, double z,
                              SpriteSet sprites, VoidPulseOptions options) {
        super(level, x, y, z);
        this.yaw = options.yaw();
        this.pitch = options.pitch();
        this.lifetime = 2;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.alpha = 1.0F;
        this.setSprite(sprites.get(0, 1));

        // Interpolate a short distance between 20 Hz server snapshots.
        float yRad = (float) Math.toRadians(this.yaw);
        float pRad = (float) Math.toRadians(this.pitch);
        this.xd = Mth.sin(yRad) * Mth.cos(pRad) * 1.65D;
        this.yd = -Mth.sin(pRad) * 1.65D;
        this.zd = Mth.cos(yRad) * Mth.cos(pRad) * 1.65D;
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
        this.alpha = 1.0F - 0.25F * this.age / this.lifetime;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        var direction = Vec3.directionFromRotation(pitch, -yaw);
        SkillMeshes.model(SkillMeshes.Asset.PULSE_BOLT, this, point, direction,
                .245, .245, .5, alpha, age + partialTick, SkillMeshes.Priority.CUE);
        SkillMeshes.model(SkillMeshes.Asset.PULSE_CORE, this, point, direction,
                .21, .21, .35, alpha, age + partialTick, SkillMeshes.Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<VoidPulseOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(VoidPulseOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double sx, double sy, double sz) {
            return new VoidPulseParticle(level, x, y, z, sprites, options);
        }
    }
}
