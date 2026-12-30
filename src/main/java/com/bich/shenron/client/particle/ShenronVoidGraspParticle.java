package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.particle.VoidGraspOptions;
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

/** Charge and tether attachments follow the entities selected by ShenronPhase2CombatGoal. */
public final class ShenronVoidGraspParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 3;
    private final int ownerId;
    private final int sourceId;
    private final int style;
    private final float radius;

    private ShenronVoidGraspParticle(ClientLevel level, double x, double y, double z,
                                    SpriteSet sprites, VoidGraspOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.sourceId = options.sourceId();
        this.style = Mth.clamp(options.style(), VoidGraspOptions.CHARGE,
                VoidGraspOptions.TETHER);
        this.radius = Mth.clamp(options.radius(), 0.5F, 10.0F);
        this.lifetime = switch (style) {
            case VoidGraspOptions.CHARGE -> 23; // from cast tick 32 to hit tick 9
            case VoidGraspOptions.PULL_PULSE -> 9;
            case VoidGraspOptions.TETHER -> 8;
            default -> 14; // impact lingers briefly into an Abyss Nova combo
        };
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
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (style == VoidGraspOptions.IMPACT) return;

        Entity owner = level.getEntity(ownerId);
        if (owner == null || !owner.isAlive()) {
            remove();
            return;
        }
        if (style == VoidGraspOptions.TETHER && level.getEntity(sourceId) == null) {
            remove();
            return;
        }
        // Vortex follows the real boss even while hovering/flying.
        setPos(owner.getX(), owner.getY(), owner.getZ());
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = age + partialTick;
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F) return;

        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        Entity owner = level.getEntity(ownerId);
        double coreY = owner == null ? 1.2 : Math.clamp(owner.getBbHeight() * .56, .9, 2.4);
        if (style == VoidGraspOptions.TETHER) {
            Entity source = level.getEntity(sourceId);
            if (owner == null || source == null) return;
            SkillMeshes.beam(Asset.GRASP_LINK, this, source.getPosition(partialTick).add(0, source.getBbHeight() * .55, 0),
                    owner.getPosition(partialTick).add(0, coreY, 0), .1, 1 - t, time, Priority.CUE);
            return;
        }
        boolean charge = style == VoidGraspOptions.CHARGE;
        double size = style == VoidGraspOptions.PULL_PULSE ? radius * (1 - t) : radius;
        SkillMeshes.ground(Asset.GRASP_CONTACT, this, point.add(0, .09, 0), size, size,
                charge ? Math.min(1, time / 5) : 1 - t, time, Priority.CUE);
        if (charge) SkillMeshes.model(Asset.BLACK_CORE, this, point.add(0, coreY, 0), SkillMeshes.FORWARD,
                .6, .6, .6, Math.min(1, time / 5), time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        if (style == VoidGraspOptions.TETHER) {
            Entity owner = level.getEntity(ownerId);
            Entity source = level.getEntity(sourceId);
            if (owner != null && source != null) {
                return new AABB(
                        Math.min(owner.getX(), source.getX()) - 1.5D,
                        Math.min(owner.getY(), source.getY()) - 1.5D,
                        Math.min(owner.getZ(), source.getZ()) - 1.5D,
                        Math.max(owner.getX(), source.getX()) + 1.5D,
                        Math.max(owner.getY() + owner.getBbHeight(),
                                source.getY() + source.getBbHeight()) + 1.5D,
                        Math.max(owner.getZ(), source.getZ()) + 1.5D);
            }
        }
        double cx = Mth.lerp(partialTick, xo, x);
        double cy = Mth.lerp(partialTick, yo, y);
        double cz = Mth.lerp(partialTick, zo, z);
        double r = radius + 1.0D;
        return new AABB(cx - r, cy - 1.0D, cz - r,
                cx + r, cy + 5.0D, cz + r);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<VoidGraspOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(VoidGraspOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronVoidGraspParticle(level, x, y, z, sprites, options);
        }
    }
}
