package com.bich.shenron.client.particle;

import com.bich.shenron.particle.AbyssNovaOptions;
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
 * Original purple/cyan Nova visual, inspired by radial shockwave and layered
 * blastwave rendering. Uses only ShenronVoid-owned textures. No hit detection.
 * A complete burst is one particle rather than hundreds of networked motes.
 */
public final class ShenronAbyssNovaParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final int ownerId;
    private final int style;
    private final float radius;
    private final float twist;

    private ShenronAbyssNovaParticle(ClientLevel level, double x, double y, double z,
                                    SpriteSet sprites, AbyssNovaOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = options.ownerId();
        this.style = Mth.clamp(options.style(), AbyssNovaOptions.CHARGE,
                AbyssNovaOptions.HP_PROTECTION);
        this.radius = Mth.clamp(options.radius(), 0.5F, 12.0F);
        this.twist = random.nextFloat() * (float) (Math.PI * 2.0D);
        this.lifetime = switch (style) {
            case AbyssNovaOptions.CHARGE -> 40;
            case AbyssNovaOptions.HP_PROTECTION -> 8;
            default -> 16;
        };
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = 0.0D;
        this.yd = 0.0D;
        this.zd = 0.0D;
        setSprite(sprites.get(0, 1));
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
        if (style == AbyssNovaOptions.CHARGE || style == AbyssNovaOptions.HP_PROTECTION) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null || !owner.isAlive()) {
                remove();
                return;
            }
            // Both windup and HP aura stay attached even when Shenron is flying.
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
        float angle = twist + time * 0.025F;
        float faceAngle = (float) Math.atan2(view.z() - z, view.x() - x);

        if (style == AbyssNovaOptions.CHARGE) {
            float fadeIn = Mth.clamp(time / 7.0F, 0.0F, 1.0F);
            // The entire 5.8-block area is telegraphed before the hit.
            ring(buffer, cx, cy + 0.10F, cz, radius, angle,
                    0.47F, 0.17F, 0.87F, 0.34F * fadeIn, false);
            ring(buffer, cx, cy + 0.16F, cz, radius * 0.985F, -angle * 0.7F,
                    0.18F, 0.77F, 1.0F, 0.21F * fadeIn, false);

            float gathering = 1.45F - 0.68F * t;
            float pulse = 0.89F + 0.11F * Mth.sin(time * 0.54F);
            ring(buffer, cx, cy + 1.20F, cz, gathering * pulse,
                    faceAngle + (float) (Math.PI * 0.5D), 0.64F, 0.25F, 1.0F,
                    (0.28F + 0.30F * t) * fadeIn, true);
            bloom(buffer, cx, cy + 1.22F, cz, 0.52F + 0.36F * t,
                    faceAngle + (float) (Math.PI * 0.5D), 0.46F, 0.23F, 0.92F,
                    (0.14F + 0.24F * t) * fadeIn);
            return;
        }

        if (style == AbyssNovaOptions.HP_PROTECTION) {
            float fade = (1.0F - t) * (0.87F + 0.13F * Mth.sin(time * 1.25F));
            ring(buffer, cx, cy + 0.95F, cz, 1.48F, angle,
                    0.25F, 0.77F, 1.0F, fade * 0.34F, false);
            ring(buffer, cx, cy + 1.13F, cz, 1.31F,
                    faceAngle + (float) (Math.PI * 0.5D), 0.62F, 0.37F, 1.0F,
                    fade * 0.27F, true);
            return;
        }

        float strength = style == AbyssNovaOptions.RAGE_COMBO ? 1.22F
                : style == AbyssNovaOptions.COMBO ? 1.09F : 1.0F;
        float wave = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        float opacity = (1.0F - t) * strength;

        // Instant full-radius flash matches the server's single AoE hit; the
        // inner decorative wave then travels outward without dealing damage.
        ring(buffer, cx, cy + 0.11F, cz, radius, angle * 0.18F,
                0.74F, 0.34F, 1.0F, opacity * 0.40F, false);
        ring(buffer, cx, cy + 0.15F, cz,
                radius * (0.12F + 0.88F * wave), -angle * 0.3F,
                0.16F, 0.77F, 1.0F, opacity * 0.80F, false);
        ring(buffer, cx, cy + 0.19F, cz,
                radius * (0.08F + 0.92F * wave), angle * 0.4F,
                0.55F, 0.17F, 0.96F, opacity * 0.52F, false);

        float shell = 1.15F + 1.75F * wave;
        ring(buffer, cx, cy + 1.17F, cz, shell,
                faceAngle + (float) (Math.PI * 0.5D), 0.52F, 0.22F, 1.0F,
                opacity * 0.51F, true);
        bloom(buffer, cx, cy + 1.25F, cz, 0.82F + 1.00F * wave,
                faceAngle + (float) (Math.PI * 0.5D), 0.71F, 0.40F, 1.0F,
                opacity * 0.39F);

        if (style == AbyssNovaOptions.RAGE_COMBO) {
            ring(buffer, cx, cy + 0.26F, cz, radius * (0.17F + 0.83F * wave),
                    angle + 0.65F, 0.22F, 0.92F, 1.0F,
                    opacity * 0.38F, false);
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float scale, float angle, float red, float green,
                      float blue, float opacity, boolean upright) {
        setSprite(sprites.get(0, 1));
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        // Horizontal ring for the area; vertical ring adds readable volume in air.
        drawPlane(buffer, x, y, z, scale,
                c, 0.0F, s,
                upright ? 0.0F : -s, upright ? 1.0F : 0.0F,
                upright ? 0.0F : c, red, green, blue, opacity);
    }

    private void bloom(VertexConsumer buffer, float x, float y, float z,
                       float scale, float angle, float red, float green,
                       float blue, float opacity) {
        setSprite(sprites.get(1, 1));
        drawPlane(buffer, x, y, z, scale,
                Mth.cos(angle), 0.0F, Mth.sin(angle),
                0.0F, 1.0F, 0.0F, red, green, blue, opacity);
    }

    private void drawPlane(VertexConsumer buffer, float x, float y, float z,
                           float radius, float ux, float uy, float uz,
                           float vx, float vy, float vz,
                           float red, float green, float blue, float opacity) {
        float ax = x - (ux + vx) * radius;
        float ay = y - (uy + vy) * radius;
        float az = z - (uz + vz) * radius;
        float bx = x + (-ux + vx) * radius;
        float by = y + (-uy + vy) * radius;
        float bz = z + (-uz + vz) * radius;
        float cx = x + (ux + vx) * radius;
        float cy = y + (uy + vy) * radius;
        float cz = z + (uz + vz) * radius;
        float dx = x + (ux - vx) * radius;
        float dy = y + (uy - vy) * radius;
        float dz = z + (uz - vz) * radius;

        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, opacity);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, opacity);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, opacity);
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, opacity);
        // Particle quads are also visible when viewed from below / behind.
        vertex(buffer, dx, dy, dz, 1.0F, 0.0F, red, green, blue, opacity * 0.72F);
        vertex(buffer, cx, cy, cz, 1.0F, 1.0F, red, green, blue, opacity * 0.72F);
        vertex(buffer, bx, by, bz, 0.0F, 1.0F, red, green, blue, opacity * 0.72F);
        vertex(buffer, ax, ay, az, 0.0F, 0.0F, red, green, blue, opacity * 0.72F);
    }

    private void vertex(VertexConsumer buffer, float x, float y, float z,
                        float u, float v, float red, float green,
                        float blue, float alpha) {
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
        // NeoForge frustum culling needs the full 5.8-block ring, not the core.
        double x = Mth.lerp(partialTick, xo, this.x);
        double y = Mth.lerp(partialTick, yo, this.y);
        double z = Mth.lerp(partialTick, zo, this.z);
        double r = radius + 1.0D;
        return new AABB(x - r, y - 3.0D, z - r,
                x + r, y + 4.5D, z + r);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<AbyssNovaOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(AbyssNovaOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronAbyssNovaParticle(level, x, y, z, sprites, options);
        }
    }
}
