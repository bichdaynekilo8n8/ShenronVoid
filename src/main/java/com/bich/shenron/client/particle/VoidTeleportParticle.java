package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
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
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        float time = age + partialTick;
        float progress = Mth.clamp(time / lifetime, 0, 1);
        float fade = 1 - progress;
        if (style == VoidTeleportOptions.ARRIVAL_RING) {
            double scale = radius * (.35 + 1.75 * (1 - fade * fade));
            SkillMeshes.ground(SkillMeshes.Asset.SHADOW_GATE, this, point.add(0, .10, 0),
                    scale, scale, .78 * fade, time, SkillMeshes.Priority.CUE);
            return;
        }
        if (style == VoidTeleportOptions.DEPARTURE) {
            double scale = radius * (1.3 * fade + .1);
            SkillMeshes.model(SkillMeshes.Asset.TELEPORT_DEPARTURE, this, point.add(0, bossHeight * .51, 0),
                    camera.getPosition().subtract(point).normalize(), scale, scale, scale,
                    .8 * Math.sin(Math.PI * progress), time, SkillMeshes.Priority.BODY);
            return;
        }
        quadSize = style == VoidTeleportOptions.AFTERIMAGE ? bossHeight * .55F : radius * (.7F + .3F * progress);
        alpha = fade;
        Vec3 relative = point.add(0, bossHeight * .5, 0).subtract(camera.getPosition());
        renderRotatedQuad(buffer, new Quaternionf(camera.rotation()), (float) relative.x,
                (float) relative.y, (float) relative.z, partialTick);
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
