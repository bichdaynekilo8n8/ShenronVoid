package com.bich.shenron.client.particle;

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
    private static final float TWO_PI = (float) (Math.PI * 2.0D);
    private static final float HALF_PI = (float) (Math.PI * 0.5D);
    private final SpriteSet sprites;
    private final int entityId;
    private final int stage;
    private final float seed;

    private ShenronPhase3CloneParticle(ClientLevel level, double x, double y, double z,
                                        SpriteSet sprites, Phase3CloneOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.entityId = options.entityId();
        this.stage = Mth.clamp(options.stage(), Phase3CloneOptions.CHARGE,
                Phase3CloneOptions.DISSOLVE);
        this.seed = random.nextFloat() * TWO_PI;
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

        Vec3 view = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTick, xo, x) - view.x());
        float cy = (float) (Mth.lerp(partialTick, yo, y) - view.y());
        float cz = (float) (Mth.lerp(partialTick, zo, z) - view.z());
        float face = (float) Math.atan2(view.z() - z, view.x() - x) + HALF_PI;
        float turn = seed + time * 0.081F;

        if (stage == Phase3CloneOptions.CHARGE) {
            float appear = Mth.clamp(time / 4.0F, 0.0F, 1.0F);
            float gather = 1.0F - 0.42F * t;
            // Four tethered runic channels coil toward the caster, foreshadowing
            // four clones without guessing invalid world spawn locations.
            for (int i = 0; i < 4; i++) {
                float angle = turn + i * HALF_PI;
                float distance = 2.4F * gather;
                float rx = cx + Mth.cos(angle) * distance;
                float rz = cz + Mth.sin(angle) * distance;
                float rise = 0.45F + Mth.sin(time * 0.22F + i) * 0.17F;
                ring(buffer, rx, cy + rise, rz, 0.80F + 0.24F * t,
                        -turn * 0.72F + i, 0.23F, 0.96F, 0.68F,
                        (0.26F + 0.28F * t) * appear);
                shard(buffer, rx, cy + 1.10F + 1.05F * t, rz,
                        0.17F + 0.10F * t, face, 0.72F, 1.0F, 0.88F,
                        (0.23F + 0.29F * t) * appear);
            }
            ring(buffer, cx, cy + 0.15F, cz, 1.60F + 0.38F * t,
                    turn * 0.34F, 0.11F, 0.82F, 0.55F, 0.36F * appear);
            bloom(buffer, cx, cy + 1.65F, cz, 0.63F + t * 0.34F,
                    face, 0.52F, 1.0F, 0.77F, (0.19F + 0.29F * t) * appear);
            return;
        }

        if (stage == Phase3CloneOptions.MATERIALIZE) {
            float veil = Mth.sin(t * (float) Math.PI);
            float solidify = Mth.clamp((t - 0.06F) / 0.55F, 0.0F, 1.0F);
            // Two counter-rotating horizontal sigils frame the real model.
            ring(buffer, cx, cy + 0.12F, cz, 1.55F + 0.49F * t,
                    turn * 0.75F, 0.14F, 0.96F, 0.61F, veil * 0.78F);
            ring(buffer, cx, cy + 3.20F - 1.45F * t, cz,
                    1.37F * (1.0F - 0.42F * t), -turn,
                    0.65F, 1.0F, 0.86F, veil * 0.50F);

            // Crossed translucent veils shrink into the actual armored clone.
            for (int i = 0; i < 2; i++) {
                float angle = turn * 0.28F + i * HALF_PI;
                upright(buffer, cx, cy + 1.53F, cz,
                        1.28F * (1.0F - 0.48F * solidify), 1.57F,
                        angle, 0.26F, 0.96F, 0.73F,
                        veil * (i == 0 ? 0.43F : 0.29F));
            }

            // Eight simulated soul fragments; a single particle draw call
            // handles the entire spiral and never allocates per-frame entities.
            for (int i = 0; i < 8; i++) {
                float angle = seed + i * TWO_PI / 8.0F + time * (i % 2 == 0 ? 0.11F : -0.09F);
                float radius = 1.75F * (1.0F - 0.85F * solidify);
                float height = 0.36F + ((i * 5) % 8) * 0.36F + 0.50F * t;
                shard(buffer, cx + Mth.cos(angle) * radius,
                        cy + height, cz + Mth.sin(angle) * radius,
                        0.19F + 0.07F * (1.0F - t), face,
                        0.65F, 1.0F, 0.86F, veil * 0.77F);
            }
            bloom(buffer, cx, cy + 1.72F, cz,
                    0.65F * (1.0F - 0.38F * t), face,
                    0.80F, 1.0F, 0.88F, veil * 0.31F);
            return;
        }

        // The former armor fragments disperse into the void on death or
        // owner cleanup, independently of the entity's removal packet.
        float fade = 1.0F - t;
        float burst = 1.0F - (1.0F - t) * (1.0F - t);
        ring(buffer, cx, cy + 0.15F, cz, 1.17F + 1.42F * burst,
                turn, 0.18F, 0.98F, 0.67F, fade * 0.60F);
        ring(buffer, cx, cy + 1.65F, cz, 0.62F + 1.55F * burst,
                -turn, 0.60F, 1.0F, 0.88F, fade * 0.35F);
        for (int i = 0; i < 10; i++) {
            float angle = seed + i * TWO_PI / 10.0F + time * 0.065F;
            float radius = 0.48F + 2.3F * burst;
            float height = 0.50F + (i % 5) * 0.49F + 0.62F * t;
            shard(buffer, cx + Mth.cos(angle) * radius,
                    cy + height, cz + Mth.sin(angle) * radius,
                    0.17F + 0.14F * fade, face,
                    0.67F, 1.0F, 0.84F, fade * 0.82F);
        }
        bloom(buffer, cx, cy + 1.38F, cz, 1.02F + 1.33F * burst,
                face, 0.42F, 0.96F, 0.74F, fade * 0.43F);
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float radius, float rotation, float red, float green,
                      float blue, float alpha) {
        setSprite(sprites.get(0, 2));
        float co = Mth.cos(rotation), si = Mth.sin(rotation);
        plane(buffer, x, y, z, radius, co, 0.0F, si,
                -si, 0.0F, co, red, green, blue, alpha);
    }

    private void bloom(VertexConsumer buffer, float x, float y, float z,
                       float radius, float rotation, float red, float green,
                       float blue, float alpha) {
        setSprite(sprites.get(1, 2));
        plane(buffer, x, y, z, radius, Mth.cos(rotation), 0.0F, Mth.sin(rotation),
                0.0F, 1.0F, 0.0F, red, green, blue, alpha);
    }

    private void upright(VertexConsumer buffer, float x, float y, float z,
                         float width, float height, float rotation, float red,
                         float green, float blue, float alpha) {
        setSprite(sprites.get(1, 2));
        float co = Mth.cos(rotation), si = Mth.sin(rotation);
        // Local plane sizes may differ on the horizontal and vertical axes.
        plane(buffer, x, y, z, 1.0F, co * width, 0.0F, si * width,
                0.0F, height, 0.0F, red, green, blue, alpha);
    }

    private void shard(VertexConsumer buffer, float x, float y, float z,
                       float radius, float rotation, float red, float green,
                       float blue, float alpha) {
        setSprite(sprites.get(2, 2));
        plane(buffer, x, y, z, radius, Mth.cos(rotation), 0.0F, Mth.sin(rotation),
                0.0F, 1.0F, 0.0F, red, green, blue, alpha);
    }

    private void plane(VertexConsumer buffer, float x, float y, float z,
                       float size, float ux, float uy, float uz,
                       float vx, float vy, float vz,
                       float red, float green, float blue, float alpha) {
        float ax = x - (ux + vx) * size;
        float ay = y - (uy + vy) * size;
        float az = z - (uz + vz) * size;
        float bx = x + (-ux + vx) * size;
        float by = y + (-uy + vy) * size;
        float bz = z + (-uz + vz) * size;
        float cx = x + (ux + vx) * size;
        float cy = y + (uy + vy) * size;
        float cz = z + (uz + vz) * size;
        float dx = x + (ux - vx) * size;
        float dy = y + (uy - vy) * size;
        float dz = z + (uz - vz) * size;

        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, alpha);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, alpha);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, alpha);
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, alpha);
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, alpha * 0.65F);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, alpha * 0.65F);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, alpha * 0.65F);
        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, alpha * 0.65F);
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
