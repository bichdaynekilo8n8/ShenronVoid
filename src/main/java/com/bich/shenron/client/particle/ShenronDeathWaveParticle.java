package com.bich.shenron.client.particle;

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
    private static final float TWO_PI = (float) (Math.PI * 2.0D);

    private final SpriteSet sprites;
    private final int ownerId;
    private final int stage;
    private final float startingRadius;
    private final float endingRadius;
    private final float twist;

    private ShenronDeathWaveParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, ShenronDeathWaveOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = options.ownerId();
        this.stage = Mth.clamp(options.stage(), ShenronDeathWaveOptions.CHARGE,
                ShenronDeathWaveOptions.SHOCKWAVE);
        this.lifetime = Mth.clamp(options.duration(), 1, 400);
        this.startingRadius = Mth.clamp(options.startingRadius(), 0.0F, 128.0F);
        this.endingRadius = Mth.clamp(options.endingRadius(), 0.0F, 128.0F);
        this.twist = random.nextFloat() * TWO_PI;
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

        Vec3 view = camera.getPosition();
        float x = (float) (Mth.lerp(partialTick, xo, this.x) - view.x());
        float y = (float) (Mth.lerp(partialTick, yo, this.y) - view.y());
        float z = (float) (Mth.lerp(partialTick, zo, this.z) - view.z());
        float face = (float) Math.atan2(view.z() - this.z, view.x() - this.x)
                + (float) (Math.PI * 0.5D);
        float angle = twist + time * (stage == ShenronDeathWaveOptions.CHARGE ? 0.11F : 0.034F);

        if (stage == ShenronDeathWaveOptions.CHARGE) {
            charge(buffer, x, y, z, face, angle, time, t);
        } else {
            shockwave(buffer, x, y, z, face, angle, t);
        }
    }

    private void charge(VertexConsumer buffer, float x, float y, float z,
                        float face, float angle, float time, float t) {
        float fadeIn = Mth.clamp(time / 10.0F, 0.0F, 1.0F);
        float radius = Mth.lerp(t * t, startingRadius, endingRadius);
        float pulse = 0.88F + 0.12F * Mth.sin(time * (0.13F + t * 0.12F));

        // A collapsing violet glyph shows the actual 10-second buildup.
        ring(buffer, 0, x, y + 0.13F, z, radius * pulse,
                angle, false, 0.61F, 0.15F, 0.97F, 0.28F * fadeIn);
        ring(buffer, 1, x, y + 0.18F, z, radius * 0.84F * pulse,
                -angle * 0.67F, false, 0.89F, 0.78F, 1.0F, 0.24F * fadeIn);

        for (int i = 0; i < 14; i++) {
            float a = angle + i * TWO_PI / 14.0F;
            float sx = x + Mth.cos(a) * radius;
            float sy = y + 1.22F + Mth.sin(a * 2.0F + time * 0.07F)
                    * (2.1F - 1.25F * t);
            float sz = z + Mth.sin(a) * radius;
            shard(buffer, sx, sy, sz, 0.20F + 0.20F * t,
                    face, 0.94F, 0.65F, 1.0F,
                    fadeIn * (0.40F + 0.50F * t));
        }

        float core = 0.48F + 0.85F * t * t;
        ring(buffer, 1, x, y + 1.25F, z, 1.65F - 0.75F * t,
                face, true, 0.95F, 0.83F, 1.0F, fadeIn * (0.18F + 0.36F * t));
        ring(buffer, 0, x, y + 1.28F, z, 1.40F - 0.64F * t,
                face + 0.92F, true, 0.54F, 0.18F, 0.86F,
                fadeIn * (0.24F + 0.37F * t));
        bloom(buffer, x, y + 1.28F, z, core, face,
                1.0F, 0.80F, 1.0F, fadeIn * (0.19F + 0.58F * t));
    }

    private void shockwave(VertexConsumer buffer, float x, float y, float z,
                           float face, float angle, float t) {
        // LINEAR radius matches the server's 40 successive damage bands.
        float radius = Mth.lerp(t, startingRadius, endingRadius);
        float opacity = 0.68F * Mth.clamp((1.0F - t) * 11.0F, 0.35F, 1.0F);

        // Layered Cataclysm-style shock rings, with original Shenron sprites.
        ring(buffer, 0, x, y + 0.08F, z, radius, angle * 0.09F,
                false, 0.65F, 0.19F, 0.94F, opacity * 0.80F);
        ring(buffer, 1, x, y + 0.16F, z, radius * 0.995F,
                -angle * 0.17F, false, 0.96F, 0.91F, 1.0F, opacity);
        ring(buffer, 0, x, y + 0.22F, z, radius * 0.968F,
                angle * 0.22F, false, 0.27F, 0.10F, 0.51F, opacity * 0.47F);

        // Sparse 3D glints communicate the advancing wall when Shenron dies
        // in mid-air. All quads live in this SAME particle, never new entities.
        for (int i = 0; i < 24; i++) {
            float a = twist + i * TWO_PI / 24.0F;
            float distance = radius * (0.985F + 0.008F * Mth.sin(i * 1.6F + t * 7.0F));
            float lift = 0.90F + 1.4F * Mth.sin(a * 3.0F + t * 12.0F);
            shard(buffer, x + Mth.cos(a) * distance, y + lift,
                    z + Mth.sin(a) * distance,
                    0.36F + (1.0F - t) * 0.52F, face,
                    0.93F, 0.78F, 1.0F, opacity * 0.55F);
        }

        // A white-violet detonation core stays visible for the first eight
        // ticks, then yields to the outward-moving ring and death animation.
        float coreFade = Mth.clamp((0.24F - t) / 0.24F, 0.0F, 1.0F);
        if (coreFade > 0.0F) {
            ring(buffer, 1, x, y + 0.95F, z, 1.25F + t * 14.0F,
                    face, true, 1.0F, 0.83F, 1.0F, coreFade * 0.52F);
            bloom(buffer, x, y + 1.04F, z, 1.7F + t * 15.0F,
                    face, 1.0F, 0.94F, 1.0F, coreFade * 0.49F);
        }
    }

    private void ring(VertexConsumer buffer, int sprite, float x, float y, float z,
                      float scale, float angle, boolean upright,
                      float red, float green, float blue, float opacity) {
        setSprite(sprites.get(sprite, 3));
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        plane(buffer, x, y, z, scale, c, 0.0F, s,
                upright ? 0.0F : -s, upright ? 1.0F : 0.0F,
                upright ? 0.0F : c, red, green, blue, opacity);
    }

    private void bloom(VertexConsumer buffer, float x, float y, float z,
                       float scale, float face, float red, float green,
                       float blue, float opacity) {
        setSprite(sprites.get(2, 3));
        plane(buffer, x, y, z, scale, Mth.cos(face), 0.0F, Mth.sin(face),
                0.0F, 1.0F, 0.0F, red, green, blue, opacity);
    }

    private void shard(VertexConsumer buffer, float x, float y, float z,
                       float scale, float face, float red, float green,
                       float blue, float opacity) {
        setSprite(sprites.get(3, 3));
        plane(buffer, x, y, z, scale, Mth.cos(face), 0.0F, Mth.sin(face),
                0.0F, 1.0F, 0.0F, red, green, blue, opacity);
    }

    private void plane(VertexConsumer buffer, float x, float y, float z,
                       float scale, float ux, float uy, float uz,
                       float vx, float vy, float vz, float r, float g,
                       float b, float alpha) {
        float ax = x - (ux + vx) * scale;
        float ay = y - (uy + vy) * scale;
        float az = z - (uz + vz) * scale;
        float bx = x + (-ux + vx) * scale;
        float by = y + (-uy + vy) * scale;
        float bz = z + (-uz + vz) * scale;
        float cx = x + (ux + vx) * scale;
        float cy = y + (uy + vy) * scale;
        float cz = z + (uz + vz) * scale;
        float dx = x + (ux - vx) * scale;
        float dy = y + (uy - vy) * scale;
        float dz = z + (uz - vz) * scale;

        vertex(buffer, ax, ay, az, 0.0F, 0.0F, r, g, b, alpha);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, r, g, b, alpha);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, r, g, b, alpha);
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, r, g, b, alpha);
        // Double-sided rings are visible from below when death occurs midair.
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, r, g, b, alpha * 0.70F);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, r, g, b, alpha * 0.70F);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, r, g, b, alpha * 0.70F);
        vertex(buffer, ax, ay, az, 0.0F, 0.0F, r, g, b, alpha * 0.70F);
    }

    private void vertex(VertexConsumer buffer, float x, float y, float z,
                        float u, float v, float r, float g, float b, float a) {
        buffer.addVertex(x, y, z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
                .setLight(0xF000F0);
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
