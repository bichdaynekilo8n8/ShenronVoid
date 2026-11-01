package com.bich.shenron.client.particle;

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
    private static final float TWO_PI = (float) (Math.PI * 2.0D);
    private static final float HALF_PI = (float) (Math.PI * 0.5D);
    private final SpriteSet sprites;
    private final int ownerId;
    private final int stage;
    private final int stack;
    private final float radius;
    private final float spin;

    private ShenronCounterBurstParticle(ClientLevel level, double x, double y, double z,
                                        SpriteSet sprites, CounterBurstOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = options.ownerId();
        this.stage = Mth.clamp(options.stage(), CounterBurstOptions.STORED_HIT,
                CounterBurstOptions.HP_PROTECTION);
        this.stack = Mth.clamp(options.stack(), 1, 3);
        this.radius = Mth.clamp(options.radius(), 0.5F, 8.0F);
        this.spin = random.nextFloat() * TWO_PI;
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

        Vec3 view = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTick, xo, x) - view.x());
        float cy = (float) (Mth.lerp(partialTick, yo, y) - view.y());
        float cz = (float) (Mth.lerp(partialTick, zo, z) - view.z());
        float angle = spin + time * 0.095F;
        float face = (float) Math.atan2(view.z() - z, view.x() - x)
                + HALF_PI;

        if (stage == CounterBurstOptions.STORED_HIT) {
            float strength = Mth.clamp(time / 3.0F, 0.0F, 1.0F) * (1.0F - t);
            float size = 0.42F + stack * 0.14F;
            // Exactly one, two or three orbiting shard marks for valid hits.
            ring(buffer, cx, cy + 1.24F, cz, size,
                    face, true, 0.99F, 0.25F, 0.66F, strength * 0.57F);
            for (int i = 0; i < stack; i++) {
                float a = angle + i * TWO_PI / stack;
                float rx = Mth.cos(a) * 1.10F;
                float rz = Mth.sin(a) * 1.10F;
                shard(buffer, cx + rx, cy + 1.15F + Mth.sin(time * 0.3F + i) * 0.12F,
                        cz + rz, 0.25F + 0.035F * stack,
                        face, 1.0F, 0.51F, 0.83F, strength * 0.87F);
            }
            bloom(buffer, cx, cy + 1.22F, cz, 0.38F + stack * 0.085F,
                    face, 0.95F, 0.30F, 0.69F, strength * 0.35F);
            return;
        }

        if (stage == CounterBurstOptions.CHARGE) {
            float fade = Mth.clamp(time / 4.0F, 0.0F, 1.0F);
            float pulse = 0.85F + 0.15F * Mth.sin(time * 0.75F);
            // Telegraph the *actual* 6.5-block server-side damage radius.
            ring(buffer, cx, cy + 0.13F, cz, radius, angle * 0.16F,
                    false, 0.95F, 0.14F, 0.53F, 0.47F * fade);
            ring(buffer, cx, cy + 0.18F, cz, radius * 0.987F, -angle * 0.23F,
                    false, 0.42F, 0.14F, 0.66F, 0.31F * fade);
            for (int i = 0; i < 3; i++) {
                float orbit = (1.42F - t * 0.62F + i * 0.21F) * pulse;
                ring(buffer, cx, cy + 0.86F + i * 0.20F, cz, orbit,
                        face + i * 0.29F, true, 0.98F, 0.31F, 0.67F,
                        (0.24F + 0.15F * t) * fade);
            }
            bloom(buffer, cx, cy + 1.26F, cz, 0.50F + 0.27F * t,
                    face, 1.0F, 0.47F, 0.78F, (0.18F + 0.31F * t) * fade);
            return;
        }

        if (stage == CounterBurstOptions.HP_PROTECTION) {
            // Strictly lasts the same eight ticks as grantSpecialHpProtection(8).
            float fade = (1.0F - t) * (0.86F + 0.14F * Mth.sin(time * 1.2F));
            ring(buffer, cx, cy + 0.98F, cz, 1.48F,
                    angle, false, 0.99F, 0.38F, 0.76F, fade * 0.40F);
            ring(buffer, cx, cy + 1.14F, cz, 1.32F,
                    face, true, 1.0F, 0.74F, 0.90F, fade * 0.39F);
            bloom(buffer, cx, cy + 1.20F, cz, 0.65F,
                    face, 1.0F, 0.57F, 0.81F, fade * 0.24F);
            return;
        }

        // Impact: full radius is visible from frame one; the traveling wave
        // below is only decorative, never a second hit or knockback event.
        float wave = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        float opacity = (1.0F - t);
        ring(buffer, cx, cy + 0.10F, cz, radius, angle * 0.17F,
                false, 1.0F, 0.36F, 0.72F, opacity * 0.52F);
        ring(buffer, cx, cy + 0.16F, cz, radius * (0.09F + 0.91F * wave), -angle * 0.35F,
                false, 0.95F, 0.16F, 0.58F, opacity * 0.83F);
        ring(buffer, cx, cy + 0.21F, cz, radius * (0.06F + 0.94F * wave), angle * 0.5F,
                false, 0.36F, 0.13F, 0.53F, opacity * 0.45F);
        ring(buffer, cx, cy + 1.30F, cz, 1.03F + wave * 1.45F,
                face, true, 1.0F, 0.25F, 0.67F, opacity * 0.48F);
        bloom(buffer, cx, cy + 1.28F, cz, 0.92F + wave * 1.05F,
                face, 1.0F, 0.60F, 0.84F, opacity * 0.48F);

        // Eight mesh shards travel with the visual shockwave. They do not
        // spawn particles or consume additional networking bandwidth.
        for (int i = 0; i < 8; i++) {
            float a = i * TWO_PI / 8.0F + spin;
            float distance = 0.75F + radius * 0.78F * wave;
            shard(buffer,
                    cx + Mth.cos(a) * distance,
                    cy + 0.45F + Mth.sin(time * 0.26F + i) * 0.16F,
                    cz + Mth.sin(a) * distance,
                    0.22F + 0.24F * (1.0F - t), face,
                    1.0F, 0.56F, 0.88F, opacity * 0.74F);
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z, float scale,
                      float angle, boolean upright, float red, float green,
                      float blue, float opacity) {
        setSprite(sprites.get(0, 2));
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        plane(buffer, x, y, z, scale, c, 0.0F, s,
                upright ? 0.0F : -s, upright ? 1.0F : 0.0F,
                upright ? 0.0F : c, red, green, blue, opacity);
    }

    private void bloom(VertexConsumer buffer, float x, float y, float z, float scale,
                       float angle, float red, float green, float blue, float opacity) {
        setSprite(sprites.get(1, 2));
        plane(buffer, x, y, z, scale, Mth.cos(angle), 0.0F, Mth.sin(angle),
                0.0F, 1.0F, 0.0F, red, green, blue, opacity);
    }

    private void shard(VertexConsumer buffer, float x, float y, float z, float scale,
                       float angle, float red, float green, float blue, float opacity) {
        setSprite(sprites.get(2, 2));
        plane(buffer, x, y, z, scale, Mth.cos(angle), 0.0F, Mth.sin(angle),
                0.0F, 1.0F, 0.0F, red, green, blue, opacity);
    }

    private void plane(VertexConsumer buffer, float x, float y, float z, float scale,
                       float ux, float uy, float uz, float vx, float vy, float vz,
                       float red, float green, float blue, float opacity) {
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

        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, opacity);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, opacity);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, opacity);
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, opacity);
        // Draw the reverse side for viewing from above and below during flight.
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, opacity * 0.70F);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, opacity * 0.70F);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, opacity * 0.70F);
        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, opacity * 0.70F);
    }

    private void vertex(VertexConsumer buffer, float x, float y, float z,
                        float u, float v, float red, float green, float blue, float alpha) {
        buffer.addVertex(x, y, z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(red, green, blue, Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(0xF000F0);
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
