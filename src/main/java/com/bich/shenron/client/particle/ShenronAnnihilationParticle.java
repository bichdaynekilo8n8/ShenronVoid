package com.bich.shenron.client.particle;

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
    private static final double TWO_PI = Math.PI * 2.0D;
    private final int ownerId;
    private final boolean charging;
    private final float spin;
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
        this.spin = random.nextFloat() * (float) TWO_PI;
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
        if (charging) renderCharge(out, camera, anchor, time, progress);
        else renderWave(out, camera, anchor, time, progress);
    }

    private void renderCharge(VertexConsumer out, Camera camera, Vec3 anchor,
                              float time, float progress) {
        Entity owner = level.getEntity(ownerId);
        if (owner == null) return;
        double yaw = Math.toRadians(owner.getYRot());
        Vec3 hand = anchor.add(Math.cos(yaw) * 0.67D, 3.05D,
                Math.sin(yaw) * 0.67D);
        double gather = progress * progress * (3.0D - 2.0D * progress);
        double pulse = 1.0D + Math.sin(time * (0.13D + 0.08D * progress)) * 0.065D;
        double sphereRadius = (0.28D + gather * 2.85D) * pulse;
        float alpha = Mth.clamp(time / 16.0F, 0.0F, 1.0F);
        double turn = spin + time * (0.055D + progress * 0.07D);

        // Translucent pulsating core and nested cross-plane great circles.
        core(out, camera, hand, sphereRadius * 0.86D, 0.43F * alpha);
        loop(out, camera, hand, sphereRadius, new Vec3(1, 0, 0),
                new Vec3(0, 0, 1), turn, 32, 0.065D + 0.09D * gather,
                0.61F, 0.24F, 1.0F, 0.72F * alpha);
        loop(out, camera, hand, sphereRadius * 1.08D, new Vec3(1, 0, 0),
                new Vec3(0, 1, 0), -turn * 0.77D, 32, 0.07D + 0.075D * gather,
                0.31F, 0.77F, 1.0F, 0.61F * alpha);
        loop(out, camera, hand, sphereRadius * 0.94D, new Vec3(0, 1, 0),
                new Vec3(0, 0, 1), turn * 1.20D, 32, 0.065D + 0.08D * gather,
                0.96F, 0.90F, 1.0F, 0.72F * alpha);

        // Rotating broken lightning trajectories wrap around the orb, not the world.
        for (int strand = 0; strand < 7; strand++) {
            double longitude = turn * (strand % 2 == 0 ? 1.0D : -0.85D)
                    + strand * TWO_PI / 7.0D;
            Vec3 previous = null;
            for (int segment = 0; segment <= 8; segment++) {
                double latitude = -Math.PI * 0.5D + segment * Math.PI / 8.0D;
                double jag = Math.sin(segment * 3.2D + time * 0.30D + strand) * 0.17D;
                double orbit = sphereRadius * (1.12D + jag);
                Vec3 next = hand.add(
                        Math.cos(longitude + segment * 0.075D) * Math.cos(latitude) * orbit,
                        Math.sin(latitude) * orbit,
                        Math.sin(longitude + segment * 0.075D) * Math.cos(latitude) * orbit);
                if (previous != null) segment(out, camera, previous, next,
                        0.035D + gather * 0.085D, 0.83F, 0.86F, 1.0F,
                        0.68F * alpha);
                previous = next;
            }
        }

        // Inward spirals convey gravitational distortion and compression.
        for (int strand = 0; strand < 5; strand++) {
            Vec3 previous = null;
            for (int i = 0; i <= 15; i++) {
                double v = i / 15.0D;
                double angle = turn + strand * TWO_PI / 5.0D + v * 3.0D;
                double radius = (5.7D - 4.1D * v) * (0.3D + 0.7D * gather);
                Vec3 next = hand.add(Math.cos(angle) * radius,
                        Math.sin(angle * 1.35D + time * 0.03D) * radius * 0.24D,
                        Math.sin(angle) * radius);
                if (previous != null) segment(out, camera, previous, next,
                        0.05D + progress * 0.07D, 0.35F, 0.18F, 0.82F,
                        0.34F * alpha * (float) (0.6D + v * 0.4D));
                previous = next;
            }
        }
    }

    private void renderWave(VertexConsumer out, Camera camera, Vec3 center,
                            float time, float progress) {
        double radius = 64.0D * progress; // exactly the server's linear front
        float alpha = Mth.clamp((float) ((1.0D - progress) * 2.7D), 0.20F, 0.80F);
        float shimmer = 0.87F + 0.13F * Mth.sin(time * 0.5F);
        // Horizontal latitudes make it unmistakably SPHERICAL, not a flat ring.
        for (int i = -3; i <= 3; i++) {
            double latitude = i * Math.PI / 8.0D;
            Vec3 bandCenter = center.add(0.0D, Math.sin(latitude) * radius, 0.0D);
            loop(out, camera, bandCenter, Math.cos(latitude) * radius,
                    new Vec3(1, 0, 0), new Vec3(0, 0, 1), spin + time * 0.02D,
                    42, 0.10D + radius * 0.013D, 0.58F, 0.31F, 1.0F,
                    alpha * shimmer * (i == 0 ? 0.9F : 0.55F));
        }
        // Longitude arcs close the sphere above and below the boss.
        for (int j = 0; j < 9; j++) {
            double yaw = spin + j * Math.PI / 9.0D;
            loop(out, camera, center, radius,
                    new Vec3(Math.cos(yaw), 0, Math.sin(yaw)),
                    new Vec3(0, 1, 0), 0.0D, 40,
                    0.10D + radius * 0.010D,
                    0.88F, 0.77F, 1.0F, alpha * 0.53F);
        }
        // Echo sphere behind the wavefront and short-lived detonation core.
        if (radius > 2.0D) loop(out, camera, center, radius * 0.96D,
                new Vec3(1, 0, 0), new Vec3(0, 0, 1), spin - time * 0.03D,
                40, 0.12D + radius * 0.012D,
                0.18F, 0.62F, 0.98F, alpha * 0.35F);
        if (progress < 0.22F) {
            core(out, camera, center, (2.0D + progress * 30.0D),
                    0.65F * (1.0F - progress / 0.22F));
        }
    }

    private void loop(VertexConsumer out, Camera camera, Vec3 center, double radius,
                      Vec3 axisA, Vec3 axisB, double rotation, int sections,
                      double width, float red, float green, float blue, float alpha) {
        Vec3 before = center.add(axisA.scale(Math.cos(rotation) * radius))
                .add(axisB.scale(Math.sin(rotation) * radius));
        for (int i = 1; i <= sections; i++) {
            double angle = rotation + i * TWO_PI / sections;
            Vec3 next = center.add(axisA.scale(Math.cos(angle) * radius))
                    .add(axisB.scale(Math.sin(angle) * radius));
            segment(out, camera, before, next, width, red, green, blue, alpha);
            before = next;
        }
    }

    private void core(VertexConsumer out, Camera camera, Vec3 center,
                      double radius, float alpha) {
        Vec3 facing = camera.getPosition().subtract(center).normalize();
        Vec3 right = facing.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 0.001D) right = new Vec3(1, 0, 0);
        right = right.normalize().scale(radius);
        Vec3 up = right.cross(facing).normalize().scale(radius);
        Vec3 a = center.subtract(right).subtract(up);
        Vec3 b = center.add(right).subtract(up);
        Vec3 c = center.add(right).add(up);
        Vec3 d = center.subtract(right).add(up);
        vertex(out, camera, a, 0.0F, 0.0F, 0.72F, 0.41F, 1.0F, alpha);
        vertex(out, camera, b, 1.0F, 0.0F, 0.72F, 0.41F, 1.0F, alpha);
        vertex(out, camera, c, 1.0F, 1.0F, 0.72F, 0.41F, 1.0F, alpha);
        vertex(out, camera, d, 0.0F, 1.0F, 0.72F, 0.41F, 1.0F, alpha);
    }

    private void segment(VertexConsumer out, Camera camera, Vec3 a, Vec3 b,
                         double width, float red, float green, float blue, float alpha) {
        Vec3 edge = b.subtract(a);
        if (edge.lengthSqr() < 1.0E-7D) return;
        Vec3 view = camera.getPosition().subtract(a.add(b).scale(0.5D));
        Vec3 perpendicular = edge.cross(view);
        if (perpendicular.lengthSqr() < 1.0E-6D)
            perpendicular = edge.cross(new Vec3(0, 1, 0));
        if (perpendicular.lengthSqr() < 1.0E-6D) return;
        perpendicular = perpendicular.normalize().scale(width);
        vertex(out, camera, a.subtract(perpendicular), 0, 0, red, green, blue, alpha);
        vertex(out, camera, a.add(perpendicular), 0, 1, red, green, blue, alpha);
        vertex(out, camera, b.add(perpendicular), 1, 1, red, green, blue, alpha);
        vertex(out, camera, b.subtract(perpendicular), 1, 0, red, green, blue, alpha);
    }

    private void vertex(VertexConsumer out, Camera camera, Vec3 pos, float u, float v,
                        float red, float green, float blue, float alpha) {
        Vec3 relative = pos.subtract(camera.getPosition());
        out.addVertex((float) relative.x, (float) relative.y, (float) relative.z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(red, green, blue, Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(0xF000F0);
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
