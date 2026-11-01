package com.bich.shenron.client.particle;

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

/**
 * A lightweight teal/indigo gravity vortex. All rings and ribbons are drawn
 * client-side by a handful of particles; real pulling and damage stay in the
 * existing server-side ShenronPhase2CombatGoal.
 *
 * Uses only ShenronVoid's own textures. No shader, additional entity, or
 * dependency on Cataclysm / Iron's Spells is required.
 */
public final class ShenronVoidGraspParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 3;
    private final SpriteSet sprites;
    private final int ownerId;
    private final int sourceId;
    private final int style;
    private final float radius;
    private final float twist;

    private ShenronVoidGraspParticle(ClientLevel level, double x, double y, double z,
                                    SpriteSet sprites, VoidGraspOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = options.ownerId();
        this.sourceId = options.sourceId();
        this.style = Mth.clamp(options.style(), VoidGraspOptions.CHARGE,
                VoidGraspOptions.TETHER);
        this.radius = Mth.clamp(options.radius(), 0.5F, 10.0F);
        this.twist = random.nextFloat() * (float) (Math.PI * 2.0D);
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

        Vec3 view = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTick, xo, x) - view.x());
        float cy = (float) (Mth.lerp(partialTick, yo, y) - view.y());
        float cz = (float) (Mth.lerp(partialTick, zo, z) - view.z());
        float angle = twist - time * 0.065F;
        Entity owner = level.getEntity(ownerId);
        float coreY = owner == null ? 1.2F
                : Mth.clamp(owner.getBbHeight() * 0.56F, 0.9F, 2.4F);

        if (style == VoidGraspOptions.TETHER) {
            renderTether(buffer, view, time, t, owner);
            return;
        }

        if (style == VoidGraspOptions.CHARGE) {
            float appear = Mth.clamp(time / 5.0F, 0.0F, 1.0F);
            float disappear = Mth.clamp((lifetime - time) / 4.0F, 0.0F, 1.0F);
            float alpha = appear * disappear;

            // Precisely the seven-block pull boundary; only a warning visual.
            ring(buffer, cx, cy + 0.10F, cz, radius, angle,
                    0.12F, 0.73F, 0.69F, alpha * 0.38F);
            ring(buffer, cx, cy + 0.17F, cz, radius * 0.985F, -angle * 0.8F,
                    0.33F, 0.25F, 0.80F, alpha * 0.26F);

            // A two-layer rotating vortex, without spawning hundreds of motes.
            float spiralSize = 1.58F - 0.55F * t;
            swirl(buffer, cx, cy + coreY, cz,
                    spiralSize * (0.94F + 0.06F * Mth.sin(time * 0.5F)),
                    angle * 3.2F, 0.15F, 0.83F, 0.77F, alpha * 0.66F);
            swirl(buffer, cx, cy + coreY + 0.18F, cz,
                    spiralSize * 0.73F, -angle * 2.5F,
                    0.50F, 0.34F, 0.95F, alpha * 0.48F);
            glow(buffer, cx, cy + coreY, cz, 0.60F + 0.18F * t,
                    0.21F, 0.73F, 0.82F, alpha * 0.29F);
            return;
        }

        if (style == VoidGraspOptions.PULL_PULSE) {
            // Repeated synchronized contractions at ticks 25, 20, 15 and 10.
            float contracted = radius * (1.0F - 0.86F * (1.0F - (1.0F - t) * (1.0F - t)));
            float alpha = (1.0F - t) * (1.0F - t);
            ring(buffer, cx, cy + 0.15F, cz, contracted, angle,
                    0.11F, 0.93F, 0.83F, alpha * 0.78F);
            swirl(buffer, cx, cy + coreY, cz, 0.62F + 0.45F * t,
                    -angle * 2.2F, 0.42F, 0.31F, 0.95F, alpha * 0.68F);
            glow(buffer, cx, cy + coreY, cz, 0.58F + 0.30F * t,
                    0.22F, 0.86F, 0.88F, alpha * 0.40F);
            return;
        }

        // The instant three-block disk accompanies the ONE server damage hit.
        // The expanding inner ring is decoration only, not a second hitbox.
        float wave = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        float fade = (1.0F - t) * (1.0F - t * 0.45F);
        ring(buffer, cx, cy + 0.13F, cz, radius, angle * 0.16F,
                0.45F, 0.21F, 0.86F, fade * 0.45F);
        ring(buffer, cx, cy + 0.20F, cz, radius * (0.07F + 0.93F * wave),
                -angle * 0.5F, 0.15F, 0.95F, 0.82F, fade * 0.91F);
        swirl(buffer, cx, cy + coreY, cz, 0.82F + 0.95F * wave,
                angle * 1.8F, 0.31F, 0.49F, 0.95F, fade * 0.58F);
        glow(buffer, cx, cy + coreY, cz, 1.00F + 0.70F * wave,
                0.35F, 0.89F, 0.93F, fade * 0.55F);
    }

    private void renderTether(VertexConsumer buffer, Vec3 view, float time,
                              float t, Entity owner) {
        Entity source = level.getEntity(sourceId);
        if (owner == null || source == null) return;

        Vec3 from = source.position().add(0.0D, source.getBbHeight() * 0.55D, 0.0D);
        Vec3 to = owner.position().add(0.0D,
                Mth.clamp(owner.getBbHeight() * 0.56D, 0.9D, 2.4D), 0.0D);
        Vec3 travel = to.subtract(from);
        if (travel.lengthSqr() < 0.10D) return;

        Vec3 facing = view.subtract(from.add(to).scale(0.5D));
        Vec3 side = travel.normalize().cross(facing.normalize());
        if (side.lengthSqr() < 1.0E-5D) side = new Vec3(0.0D, 0.0D, 1.0D);
        side = side.normalize();

        float fade = Mth.sin((float) Math.PI * t);
        float traveling = (time * 0.25F) % 1.0F;
        // A translucent, curved outer ribbon with a moving cyan highlight.
        ribbon(buffer, view, from, travel, side, time, traveling,
                0.20F, 0.23F, 0.18F, 0.60F, fade * 0.42F, false);
        ribbon(buffer, view, from, travel, side, time, traveling,
                0.090F, 0.10F, 0.94F, 0.86F, fade * 0.87F, true);
    }

    private void ribbon(VertexConsumer buffer, Vec3 view, Vec3 from, Vec3 travel,
                        Vec3 side, float time, float traveling, float width,
                        float r, float g, float b, float opacity, boolean highlight) {
        setSprite(sprites.get(3, LAST_SPRITE));
        final int segments = 6;
        for (int i = 0; i < segments; i++) {
            float a = i / (float) segments;
            float z = (i + 1) / (float) segments;
            Vec3 start = curvedPoint(from, travel, side, time, a).subtract(view);
            Vec3 end = curvedPoint(from, travel, side, time, z).subtract(view);

            float middle = (a + z) * 0.5F;
            float passing = 1.0F - Mth.clamp(Math.abs(middle - traveling) * 2.7F, 0.0F, 1.0F);
            float strength = highlight ? (0.17F + 0.83F * passing) : 1.0F;
            float alpha = opacity * strength * Mth.sin((float) Math.PI * middle);
            Vec3 sideways = side.scale(width * (0.74F + 0.26F * passing));
            texturedQuad(buffer,
                    start.subtract(sideways), end.subtract(sideways),
                    end.add(sideways), start.add(sideways),
                    a, z, r, g, b, alpha);
        }
    }

    private static Vec3 curvedPoint(Vec3 from, Vec3 travel, Vec3 side,
                                     float time, float progress) {
        double arc = Math.sin(progress * Math.PI);
        double oscillation = Math.sin(time * 0.5F + progress * 8.0F);
        return from.add(travel.scale(progress))
                .add(side.scale(arc * (0.24D + 0.09D * oscillation)))
                .add(0.0D, arc * 0.14D, 0.0D);
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float scale, float angle, float r, float g, float b,
                      float alpha) {
        setSprite(sprites.get(0, LAST_SPRITE));
        float c = Mth.cos(angle), s = Mth.sin(angle);
        plane(buffer, x, y, z, scale,
                c, 0.0F, s, -s, 0.0F, c, r, g, b, alpha);
    }

    private void swirl(VertexConsumer buffer, float x, float y, float z,
                       float scale, float angle, float r, float g, float b,
                       float alpha) {
        setSprite(sprites.get(1, LAST_SPRITE));
        float c = Mth.cos(angle), s = Mth.sin(angle);
        plane(buffer, x, y, z, scale,
                c, 0.0F, s, -s, 0.0F, c, r, g, b, alpha);
    }

    private void glow(VertexConsumer buffer, float x, float y, float z,
                      float scale, float r, float g, float b,
                      float alpha) {
        setSprite(sprites.get(2, LAST_SPRITE));
        // Camera-facing bloom; ring and swirl remain horizontal in-world.
        // x/z are already camera-relative coordinates; the camera is (0, 0, 0).
        float facing = (float) Math.atan2(-z, -x);
        plane(buffer, x, y, z, scale,
                -Mth.sin(facing), 0.0F, Mth.cos(facing),
                0.0F, 1.0F, 0.0F, r, g, b, alpha);
    }

    private void plane(VertexConsumer buffer, float x, float y, float z,
                       float scale, float ux, float uy, float uz,
                       float vx, float vy, float vz,
                       float r, float g, float b, float alpha) {
        Vec3 u = new Vec3(ux * scale, uy * scale, uz * scale);
        Vec3 v = new Vec3(vx * scale, vy * scale, vz * scale);
        Vec3 center = new Vec3(x, y, z);
        texturedQuad(buffer,
                center.subtract(u).subtract(v), center.subtract(u).add(v),
                center.add(u).add(v), center.add(u).subtract(v),
                0.0F, 1.0F, r, g, b, alpha);
    }

    private void texturedQuad(VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                              float fromU, float toU,
                              float r, float g, float blue, float alpha) {
        vertex(buffer, a, fromU, 0.0F, r, g, blue, alpha);
        vertex(buffer, b, toU, 0.0F, r, g, blue, alpha);
        vertex(buffer, c, toU, 1.0F, r, g, blue, alpha);
        vertex(buffer, d, fromU, 1.0F, r, g, blue, alpha);
        vertex(buffer, d, fromU, 1.0F, r, g, blue, alpha * 0.76F);
        vertex(buffer, c, toU, 1.0F, r, g, blue, alpha * 0.76F);
        vertex(buffer, b, toU, 0.0F, r, g, blue, alpha * 0.76F);
        vertex(buffer, a, fromU, 0.0F, r, g, blue, alpha * 0.76F);
    }

    private void vertex(VertexConsumer buffer, Vec3 point, float u, float v,
                        float r, float g, float b, float alpha) {
        buffer.addVertex((float) point.x, (float) point.y, (float) point.z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(r, g, b, Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(0xF000F0);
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
