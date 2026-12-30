package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.particle.Phase3CloneOptions;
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
 * Spectral Rebirth: emerald runes, converging ghost veils and soul shards.
 * One batched visual mesh per stage; no additional gameplay entities, tick
 * damage, light sources, or particles created by the client.
 * The existing GeckoLib Shenron entity remains the only visible 3D model.
 */
public final class ShenronPhase3CloneParticle extends TextureSheetParticle {
    private final int entityId;
    private final int stage;

    private ShenronPhase3CloneParticle(ClientLevel level, double x, double y, double z,
                                        SpriteSet sprites, Phase3CloneOptions options) {
        super(level, x, y, z);
        this.entityId = options.entityId();
        this.stage = Mth.clamp(options.stage(), Phase3CloneOptions.CHARGE,
                Phase3CloneOptions.DISSOLVE);
        this.lifetime = switch (stage) {
            case Phase3CloneOptions.CHARGE -> 23;
            case Phase3CloneOptions.MATERIALIZE -> 22;
            default -> 18;
        };
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, 2));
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
        // The summoning focus and materializing sigil track a flying boss or
        // clone. Dissolve deliberately persists at the final death position.
        if (stage != Phase3CloneOptions.DISSOLVE) {
            Entity entity = level.getEntity(entityId);
            if (entity != null && entity.isAlive()) {
                setPos(entity.getX(), entity.getY(), entity.getZ());
            }
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = age + partialTick;
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F) return;

        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        boolean charge = stage == Phase3CloneOptions.CHARGE;
        double opacity = charge ? Math.min(1, time / 4) : 1 - t;
        SkillMeshes.ground(Asset.SHADOW_GATE, this, point, 1.55, 1.55, opacity, time, Priority.CUE);
        SkillMeshes.model(stage == Phase3CloneOptions.MATERIALIZE ? Asset.CLONE_BIRTH : Asset.CLONE_FOG,
                this, point, SkillMeshes.FORWARD, 1.3, 3, 1.3, opacity, time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double px = Mth.lerp(partialTick, xo, x);
        double py = Mth.lerp(partialTick, yo, y);
        double pz = Mth.lerp(partialTick, zo, z);
        return new AABB(px - 5.0D, py - 1.0D, pz - 5.0D,
                px + 5.0D, py + 5.0D, pz + 5.0D);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<Phase3CloneOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(Phase3CloneOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronPhase3CloneParticle(level, x, y, z, sprites, options);
        }
    }
}
