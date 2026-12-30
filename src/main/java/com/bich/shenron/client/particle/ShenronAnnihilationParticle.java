package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.particle.ShenronDeathWaveOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One client-only particle draws the entire overhead singularity or spherical
 * 64-block blast. Bounded mesh, no per-frame entity/particle spawning.
 * Server wave geometry/targeting is completely independent of these graphics.
 */
public final class ShenronAnnihilationParticle extends TextureSheetParticle {
    private final int ownerId;
    private final boolean charging;
    private final Entity actor;
    private int previous, step = -1;
    private long sampled;

    public void snapshot(int next) {
        if (next < step) return;
        previous = step < 0 ? Math.max(0, next - 1) : step;
        step = next;
        sampled = level.getGameTime();
    }

    public ShenronAnnihilationParticle(ClientLevel level, double x, double y, double z,
                                       SpriteSet sprites, ShenronDeathWaveOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.actor = level.getEntity(ownerId);
        this.charging = options.stage() == ShenronDeathWaveOptions.ANNIHILATION_CHARGE;
        this.lifetime = Mth.clamp(options.duration(), 1, 240);
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, 3));
        if (!charging) ShenronDeathCameraShake.track(level, new Vec3(x, y, z),
                lifetime, options.endingRadius(), this::isAlive, this::waveTime);
    }

    private double waveTime(double partial) {
        return step < 0 ? age + partial : Mth.lerp(level.getGameTime() == sampled ? partial : 1, previous, step);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (charging) {
            if (!(actor instanceof com.bich.shenron.entity.ShenronBossEntity boss)
                    || actor != level.getEntity(ownerId) || !actor.isAlive() || !boss.isAnnihilationCharging()) {
                remove();
                return;
            }
            age = boss.getAnnihilationChargeTicks();
            setPos(actor.getX(), actor.getY(), actor.getZ());
        } else if (step >= 0) {
            if (level.getGameTime() - sampled > (step >= lifetime ? 1 : 7)) remove();
        } else if (age++ >= lifetime) {
            remove();
        }
    }

    @Override
    public void render(VertexConsumer out, Camera camera, float partial) {
        float time = age + partial;
        if (charging && actor instanceof com.bich.shenron.entity.ShenronBossEntity boss) {
            time = boss.getAnnihilationChargeTicks() + boss.temporalRenderPartial(partial) * boss.getCombatPlaybackRate();
        } else if (step >= 0) {
            time = (float) waveTime(partial);
        }
        float progress = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (progress >= 1.0F) return;
        Vec3 anchor = new Vec3(Mth.lerp(partial, xo, x),
                Mth.lerp(partial, yo, y), Mth.lerp(partial, zo, z));
        if (charging) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null) return;
            double yaw = Math.toRadians(owner.getYRot());
            Vec3 hand = anchor.add(Math.cos(yaw) * .67, 3.05, Math.sin(yaw) * .67);
            double size = .25 + progress * progress * (3 - 2 * progress);
            SkillMeshes.model(Asset.ANNIHILATION_CORE, this, hand, SkillMeshes.FORWARD,
                    size, size, size, .92, time, Priority.CUE);
            SkillMeshes.model(Asset.ANNIHILATION_INTAKE, this, hand, SkillMeshes.FORWARD,
                    3 * size, 3 * size, 3 * size, .7, time, Priority.BODY);
        } else {
            double radius = 64 * progress;
            double opacity = Math.clamp((1 - progress) * 2.7, .2, .8);
            SkillMeshes.model(Asset.NOVA_PRESSURE, this, anchor, SkillMeshes.FORWARD,
                    radius, radius, radius, opacity, time, Priority.CUE);
            SkillMeshes.ground(Asset.ANNIHILATION_FRONT, this, anchor, radius, radius, opacity, time, Priority.CUE);
        }
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double extent = charging ? 9.0D : 68.0D;
        return new AABB(x - extent, y - extent, z - extent,
                x + extent, y + extent, z + extent);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }
}
