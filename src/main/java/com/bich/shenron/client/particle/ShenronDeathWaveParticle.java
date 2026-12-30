package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.particle.ShenronDeathWaveOptions;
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
 * One network particle renders the whole 10-second inward charge or the
 * 40-tick, 64-block death wave. Geometry is cosmetic, no damage or physics.
 * Only ShenronVoid-owned sprites are used; no external mod dependency.
 */
public final class ShenronDeathWaveParticle extends TextureSheetParticle {

    private final int ownerId;
    private final int stage;
    private final float startingRadius;
    private final float endingRadius;

    private ShenronDeathWaveParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, ShenronDeathWaveOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.stage = Mth.clamp(options.stage(), ShenronDeathWaveOptions.CHARGE,
                ShenronDeathWaveOptions.SHOCKWAVE);
        this.lifetime = Mth.clamp(options.duration(), 1, 400);
        this.startingRadius = Mth.clamp(options.startingRadius(), 0.0F, 128.0F);
        this.endingRadius = Mth.clamp(options.endingRadius(), 0.0F, 128.0F);
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, 3));

        if (stage == ShenronDeathWaveOptions.SHOCKWAVE) {
            ShenronDeathCameraShake.register(level, new Vec3(x, y, z),
                    lifetime, startingRadius, endingRadius);
        }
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
        if (stage == ShenronDeathWaveOptions.CHARGE) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null || !owner.isAlive()) {
                remove();
                return;
            }
            // Charge stays with the body. The shockwave is intentionally
            // anchored to the original detonation point during the fall.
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
        boolean charge = stage == ShenronDeathWaveOptions.CHARGE;
        float radius = Mth.lerp(charge ? t * t : t, startingRadius, endingRadius);
        double opacity = charge ? Math.min(1, time / 10) : .68 * Math.clamp((1 - t) * 11, .35, 1);
        SkillMeshes.ground(charge ? Asset.SUMMON_SEAL : Asset.AWAKENING_SHOCK, this, point.add(0, .1, 0),
                radius, radius, opacity, time, Priority.CUE);
        if (charge) SkillMeshes.model(Asset.SUMMON_MOTES, this, point.add(0, 1.2, 0), SkillMeshes.FORWARD,
                radius, 1.8, radius, opacity, time, Priority.BODY);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double cx = Mth.lerp(partialTick, xo, x);
        double cy = Mth.lerp(partialTick, yo, y);
        double cz = Mth.lerp(partialTick, zo, z);
        double range = Math.max(startingRadius, endingRadius) + 5.0D;
        return new AABB(cx - range, cy - 6.0D, cz - range,
                cx + range, cy + 7.0D, cz + range);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<ShenronDeathWaveOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(ShenronDeathWaveOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            if (options.stage() == ShenronDeathWaveOptions.ANNIHILATION_CHARGE
                    || options.stage() == ShenronDeathWaveOptions.ANNIHILATION_WAVE)
                return new ShenronAnnihilationParticle(level, x, y, z, sprites, options);
            return new ShenronDeathWaveParticle(level, x, y, z, sprites, options);
        }
    }
}
