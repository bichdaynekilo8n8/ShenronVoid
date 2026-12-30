package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.particle.AbyssNovaOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Original purple/cyan Nova visual, inspired by radial shockwave and layered
 * blastwave rendering. Uses only ShenronVoid-owned textures. No hit detection.
 * A complete burst is one particle rather than hundreds of networked motes.
 */
public final class ShenronAbyssNovaParticle extends TextureSheetParticle {
    private final int ownerId;
    private final int style;
    private final float radius;

    private ShenronAbyssNovaParticle(ClientLevel level, double x, double y, double z,
                                    SpriteSet sprites, AbyssNovaOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.style = Mth.clamp(options.style(), AbyssNovaOptions.CHARGE,
                AbyssNovaOptions.HP_PROTECTION);
        this.radius = Mth.clamp(options.radius(), 0.5F, 12.0F);
        this.lifetime = switch (style) {
            case AbyssNovaOptions.CHARGE -> 40;
            case AbyssNovaOptions.HP_PROTECTION -> 8;
            default -> 16;
        };
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = 0.0D;
        this.yd = 0.0D;
        this.zd = 0.0D;
        setSprite(sprites.get(0, 1));
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (style == AbyssNovaOptions.CHARGE || style == AbyssNovaOptions.HP_PROTECTION) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null || !owner.isAlive()) {
                remove();
                return;
            }
            // Both windup and HP aura stay attached even when Shenron is flying.
            setPos(owner.getX(), owner.getY(), owner.getZ());
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = age + partialTick;
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F) return;

        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        if (style == AbyssNovaOptions.HP_PROTECTION) {
            SkillMeshes.model(Asset.SILVER_WARD, this, point.add(0, 1.2, 0), SkillMeshes.FORWARD,
                    1.3, 1.5, 1.3, 1 - t, time, Priority.BODY);
            return;
        }
        boolean charging = style == AbyssNovaOptions.CHARGE;
        SkillMeshes.ground(charging ? Asset.SILVER_MARK : Asset.NOVA_FRONT, this, point.add(0, .1, 0),
                radius, radius, charging ? Math.min(1, time / 7) : 1 - t, time, Priority.CUE);
        double size = charging ? .3 + t : radius * (1 - Math.pow(1 - t, 3));
        SkillMeshes.model(Asset.NOVA_PRESSURE, this, point.add(0, 1, 0), SkillMeshes.FORWARD, size, size, size,
                charging ? .65 : .5 * (1 - t), time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        // NeoForge frustum culling needs the full 5.8-block ring, not the core.
        double x = Mth.lerp(partialTick, xo, this.x);
        double y = Mth.lerp(partialTick, yo, this.y);
        double z = Mth.lerp(partialTick, zo, this.z);
        double r = radius + 1.0D;
        return new AABB(x - r, y - 3.0D, z - r,
                x + r, y + 4.5D, z + r);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<AbyssNovaOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(AbyssNovaOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronAbyssNovaParticle(level, x, y, z, sprites, options);
        }
    }
}
