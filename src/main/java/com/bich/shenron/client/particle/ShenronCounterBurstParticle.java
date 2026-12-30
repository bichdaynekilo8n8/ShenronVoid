package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.particle.CounterBurstOptions;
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
 * Hot-magenta recoil glyph: three registered hits, a 6.5-block warning,
 * one radial impact, and an eight-tick HP ward. Geometry is client-only;
 * no additional entities, damage checks, or per-frame particle spawning.
 */
public final class ShenronCounterBurstParticle extends TextureSheetParticle {
    private final int ownerId;
    private final int stage;
    private final int stack;
    private final float radius;

    private ShenronCounterBurstParticle(ClientLevel level, double x, double y, double z,
                                        SpriteSet sprites, CounterBurstOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.stage = Mth.clamp(options.stage(), CounterBurstOptions.STORED_HIT,
                CounterBurstOptions.HP_PROTECTION);
        this.stack = Mth.clamp(options.stack(), 1, 3);
        this.radius = Mth.clamp(options.radius(), 0.5F, 8.0F);
        this.lifetime = switch (stage) {
            case CounterBurstOptions.STORED_HIT -> 15;
            case CounterBurstOptions.CHARGE -> 16;
            case CounterBurstOptions.HP_PROTECTION -> 8;
            default -> 15;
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
        // Only the shockwave remains at its impact point; the three other
        // effects must follow Shenron when its AI makes it move or fly.
        if (stage != CounterBurstOptions.IMPACT) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null || !owner.isAlive()) {
                remove();
                return;
            }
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
        if (stage == CounterBurstOptions.STORED_HIT) {
            double size = .6 + stack * .1;
            SkillMeshes.model(Asset.SILVER_SHARDS, this, point.add(0, 1, 0), SkillMeshes.FORWARD,
                    size, size, size, 1 - t, time, Priority.BODY);
            return;
        }
        boolean charge = stage == CounterBurstOptions.CHARGE;
        SkillMeshes.ground(charge ? Asset.SILVER_MARK : Asset.COUNTER_FRONT, this, point.add(0, .06, 0),
                radius, radius, charge ? Math.min(1, time / 4) : 1 - t, time, Priority.CUE);
        if (charge)
            SkillMeshes.model(Asset.BEAM_CHARGE, this, point.add(0, 1.2, 0), SkillMeshes.FORWARD,
                    .7, .7, .7, .6 + .3 * t, time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double x = Mth.lerp(partialTick, xo, this.x);
        double y = Mth.lerp(partialTick, yo, this.y);
        double z = Mth.lerp(partialTick, zo, this.z);
        double spread = stage == CounterBurstOptions.IMPACT
                || stage == CounterBurstOptions.CHARGE ? radius + 1.0D : 3.0D;
        return new AABB(x - spread, y - 2.0D, z - spread,
                x + spread, y + 4.5D, z + spread);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<CounterBurstOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(CounterBurstOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronCounterBurstParticle(level, x, y, z, sprites, options);
        }
    }
}
